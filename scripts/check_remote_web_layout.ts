import { createServer } from 'node:http';
import { readFileSync, mkdirSync, writeFileSync } from 'node:fs';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
const root=resolve(fileURLToPath(new URL('..',import.meta.url)));
// Uses an already installed Chrome; never downloads a browser.

const output=process.argv[2] ?? root+'/docs/qa/2026-10-25-live-input'; mkdirSync(output,{recursive:true});
let ready=false,text='',revision=0;
const receivedCommands:string[]=[];
const server=createServer(async(req,res)=>{
 res.setHeader('Content-Type','application/json');
 if(req.url==='/api/input/status') return res.end(JSON.stringify({ready,controlReady:true,text,revision}));
 if(req.url==='/api/pairing/device') return res.end(JSON.stringify({name:'测试手机'}));
 if(req.method==='POST') { let body='';for await(const chunk of req) body+=chunk; const p=new URLSearchParams(body);
 if(req.url==='/input'){text=p.get('text')??'';revision++;}
 if(req.url==='/api/control'){receivedCommands.push(p.get('command')??'');if(p.get('command')==='cancelInput')ready=false;}
 return res.end(JSON.stringify({ok:true,text,revision})); }
 const file=req.url==='/input'?'index.html':req.url?.replace('/input/','');
 try{res.setHeader('Content-Type',file?.endsWith('.css')?'text/css':file?.endsWith('.js')?'text/javascript':file?.endsWith('.png')?'image/png':'text/html');res.end(readFileSync(root+'/app/src/main/assets/remote_input/'+file));}catch{res.statusCode=404;res.end();}
});
await new Promise<void>(r=>server.listen(9434,'127.0.0.1',r));
const chrome=spawn(process.env.CHROME_PATH ?? '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',['--headless=new','--no-first-run','--no-default-browser-check','--remote-debugging-port=9433','--user-data-dir=/private/tmp/biliwave-layout-chrome','about:blank'],{stdio:'ignore'});
let ws:WebSocket|undefined;
try{
 let targets:any[]=[];for(let i=0;i<40;i++){try{targets=await(await fetch('http://127.0.0.1:9433/json')).json();break;}catch{await delay(100);}}
 ws=new WebSocket(targets.find(t=>t.type==='page').webSocketDebuggerUrl);await new Promise(r=>ws!.addEventListener('open',r,{once:true}));
 let id=0;const waiting=new Map<number,{resolve:(v:any)=>void,reject:(e:any)=>void}>();ws.addEventListener('message',event=>{const m=JSON.parse(String(event.data));const p=waiting.get(m.id);if(p){waiting.delete(m.id);m.error?p.reject(m.error):p.resolve(m.result);}});
 function call(method:string,params:Record<string,unknown>={}){return new Promise<any>((resolve,reject)=>{const n=++id;waiting.set(n,{resolve,reject});ws!.send(JSON.stringify({id:n,method,params}));});}
 async function evaluate(expression:string){const r=await call('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});if(r.exceptionDetails)throw Error(JSON.stringify(r.exceptionDetails));return r.result.value;}
 const cases=[];
 for(const [width,height] of [[320,568],[375,667],[390,844],[430,932],[844,390]]){
  ready=false;await call('Emulation.setDeviceMetricsOverride',{width,height,deviceScaleFactor:1,mobile:true});await call('Page.navigate',{url:'http://127.0.0.1:9434/input'});await delay(450);
  for(const editing of [false,true]){
   ready=editing;await delay(editing?1200:100);
   const result=await evaluate(`(()=>{const f=document.querySelector('#input-form'),r=f.getBoundingClientRect();const t=document.querySelector('#touchpad').getBoundingClientRect(),b=document.querySelector('#send').getBoundingClientRect(),i=document.querySelector('#text').getBoundingClientRect();return {touchHeight:t.height,searchWidth:b.width,searchHeight:b.height,searchRightGap:i.right-b.right,searchMarginTop:parseFloat(getComputedStyle(document.querySelector('#send')).marginTop),searchMarginBottom:parseFloat(getComputedStyle(document.querySelector('#send')).marginBottom),width:innerWidth,scrollWidth:document.documentElement.scrollWidth,height:innerHeight,scrollHeight:document.documentElement.scrollHeight,editorVisible:!f.hidden,editorTop:r.top,focused:document.activeElement?.id,buttons:[...document.querySelectorAll('.remote button')].map(x=>({id:x.id,width:x.getBoundingClientRect().width,height:x.getBoundingClientRect().height}))}})()`);
   if(result.scrollWidth>width+1||result.editorVisible!==editing)throw Error(JSON.stringify({width,height,editing,result}));
   if(!editing&&result.scrollHeight>height+1)throw Error('Remote mode scrolls '+JSON.stringify({width,height,result}));
   if(editing&&(Math.abs(result.searchWidth-76)>1||Math.abs(result.searchHeight-36)>1||Math.abs(result.searchRightGap)>1||result.searchMarginTop<8||result.searchMarginBottom<8))throw Error('Editor search geometry '+JSON.stringify({width,height,result}));
   if(width===390&&height===844&&!editing&&result.touchHeight<300)throw Error('Touchpad does not fill remaining height');
   await evaluate(`document.querySelector('#mode-direction').click()`);
   const direction=await evaluate(`(()=>{const r=document.querySelector('#direction-pad').getBoundingClientRect(),c=document.querySelector('#ok').getBoundingClientRect();return {width:r.width,height:r.height,confirmWidth:c.width,confirmHeight:c.height}})()`);
   if(Math.abs(direction.width-direction.height)>1||Math.abs(direction.confirmWidth-direction.confirmHeight)>1||direction.confirmWidth<44)throw Error('Direction keys stretched '+JSON.stringify({width,height,editing,direction}));
   await evaluate(`document.querySelector('#mode-touch').click()`);
   cases.push({width,height,editing,direction,...result});
   if(width===390){
    const s=await call('Page.captureScreenshot',{format:'png'});writeFileSync(output+`/web-${editing?'input':'remote'}-390.png`,Buffer.from(s.data,'base64'));
    if(!editing){
     await evaluate(`document.querySelector('#mode-direction').click()`);await delay(120);
     const geometry=await evaluate(`(()=>{const b=document.querySelector('#back').getBoundingClientRect(),p=document.querySelector('#playPause').getBoundingClientRect(),m=document.querySelector('#menu').getBoundingClientRect();return {back:b.width,play:p.width,menu:m.width,backX:b.x,playX:p.x,menuX:m.x,width:document.documentElement.scrollWidth,height:document.documentElement.scrollHeight}})()`);
     if(!(geometry.back>geometry.play&&geometry.backX>geometry.playX&&geometry.backX<geometry.menuX)||geometry.width>width+1||geometry.height>height+1)throw Error('Direction mode layout '+JSON.stringify(geometry));
     const d=await call('Page.captureScreenshot',{format:'png'});writeFileSync(output+'/web-direction-390.png',Buffer.from(d.data,'base64'));
     await evaluate(`document.querySelector('#mode-touch').click()`);
    }
   }
  }
 }
 ready=true; text='电视初始'; revision++;
 await call('Emulation.setDeviceMetricsOverride',{width:390,height:844,deviceScaleFactor:1,mobile:true});
 await call('Page.navigate',{url:'http://127.0.0.1:9434/input'}); await delay(500);
 if(await evaluate(`document.querySelector('#text').value`)!==text)throw Error('TV initial text not reflected');
 await evaluate(`(()=>{const i=document.querySelector('#text');i.value='手机中文😀';i.dispatchEvent(new Event('input',{bubbles:true}));})()`);await delay(350);
 if(text!=='手机中文😀')throw Error('Browser live edit did not sync');
 text='电视修改';revision++;await delay(800);
 if(await evaluate(`document.querySelector('#text').value`)!==text)throw Error('TV changed text not reflected');
 await evaluate(`document.querySelector('#clear').click()`);await delay(200);
 if(text!=='')throw Error('Clear did not sync');
 await evaluate(`document.querySelector('#cancel').click()`);await delay(250);
 if(ready||!await evaluate(`document.querySelector('#input-form').hidden`))throw Error('Cancel did not leave input mode');
 ready=false;await call('Page.navigate',{url:'http://127.0.0.1:9434/input'});await delay(450);
 const pad=await evaluate(`(()=>{const r=document.querySelector('#touchpad').getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()`);
 const point=(dx=0,dy=0)=>({x:pad.x+dx,y:pad.y+dy,id:1,radiusX:2,radiusY:2,force:1});
 async function touch(type:string,points:unknown[]){await call('Input.dispatchTouchEvent',{type,touchPoints:points});await delay(45);}
 receivedCommands.length=0;await touch('touchStart',[point()]);await touch('touchEnd',[]);await delay(180);
 if(receivedCommands.join(',')!=='ok')throw Error('Tap not single confirmation: '+receivedCommands);
 receivedCommands.length=0;await touch('touchStart',[point()]);await touch('touchMove',[point(80,0)]);await touch('touchMove',[point(0,0)]);await touch('touchEnd',[]);await delay(200);
 if(receivedCommands.includes('ok')||!receivedCommands.includes('right'))throw Error('Drag confused with tap: '+receivedCommands);
 receivedCommands.length=0;await touch('touchStart',[point()]);await touch('touchCancel',[]);await delay(150);
 if(receivedCommands.length)throw Error('Cancelled touch emitted command: '+receivedCommands);
 const gestures=['CDP touch tap single confirm','CDP drag and reverse never confirm','CDP pointer cancel no confirm'];
 const behavior=['TV initial text','browser live text','TV changed text','clear sync','cancel remote mode'];
 writeFileSync(output+'/layout.json',JSON.stringify({gestures,behavior,scope:'Desktop Chrome mobile viewport emulation; not iOS software keyboard validation',cases},null,2)+'\n');console.log('PASS layout:',cases.length,'viewport/mode cases');
}finally{ws?.close();chrome.kill();server.close();}
