package dev.frost819.newbv.app.viewmodel.pgc

import dev.frost819.newbv.biliapi.entity.pgc.PgcType
import dev.frost819.newbv.biliapi.entity.pgc.index.Area
import dev.frost819.newbv.biliapi.entity.pgc.index.Copyright
import dev.frost819.newbv.biliapi.entity.pgc.index.IndexOrder
import dev.frost819.newbv.biliapi.entity.pgc.index.IndexOrderType
import dev.frost819.newbv.biliapi.entity.pgc.index.IsFinish
import dev.frost819.newbv.biliapi.entity.pgc.index.PgcIndexParam
import dev.frost819.newbv.biliapi.entity.pgc.index.Producer
import dev.frost819.newbv.biliapi.entity.pgc.index.ReleaseDate
import dev.frost819.newbv.biliapi.entity.pgc.index.SeasonMonth
import dev.frost819.newbv.biliapi.entity.pgc.index.SeasonStatus
import dev.frost819.newbv.biliapi.entity.pgc.index.SeasonVersion
import dev.frost819.newbv.biliapi.entity.pgc.index.SpokenLanguage
import dev.frost819.newbv.biliapi.entity.pgc.index.Style
import dev.frost819.newbv.biliapi.entity.pgc.index.Year

/** 索引请求的完整筛选快照；排序与方向独立保存，其余字段只展示当前分区实际支持的选项。 */
data class PgcIndexFilters(
    val order: IndexOrder = IndexOrder.FollowCount,
    val direction: IndexOrderType = IndexOrderType.Desc,
    val version: SeasonVersion = SeasonVersion.All,
    val language: SpokenLanguage = SpokenLanguage.All,
    val area: Area = Area.All,
    val finish: IsFinish = IsFinish.All,
    val copyright: Copyright = Copyright.All,
    val status: SeasonStatus = SeasonStatus.All,
    val month: SeasonMonth = SeasonMonth.All,
    val producer: Producer = Producer.All,
    val year: Year = Year.All,
    val releaseDate: ReleaseDate = ReleaseDate.All,
    val style: Style = Style.All,
) {
    companion object {
        /** 切换六个 PGC 分区时使用各分区真实支持的首个排序，清除上一分区条件。 */
        fun defaults(type: PgcType): PgcIndexFilters = PgcIndexFilters(order = IndexOrder.getList(type).first())
    }

    internal fun rows(type: PgcType): List<PgcIndexFilterRow> =
        buildList {
            addIfSupported(PgcIndexField.Order, order, IndexOrder.getList(type))
            addIfSupported(PgcIndexField.Direction, direction, IndexOrderType.entries)
            addIfSupported(PgcIndexField.Version, version, SeasonVersion.getList(type))
            addIfSupported(PgcIndexField.Language, language, SpokenLanguage.getList(type))
            addIfSupported(PgcIndexField.Area, area, Area.getList(type))
            addIfSupported(PgcIndexField.Finish, finish, IsFinish.getList(type))
            addIfSupported(PgcIndexField.Copyright, copyright, Copyright.getList(type))
            addIfSupported(PgcIndexField.Status, status, SeasonStatus.getList(type))
            addIfSupported(PgcIndexField.Month, month, SeasonMonth.getList(type))
            addIfSupported(PgcIndexField.Producer, producer, Producer.getList(type))
            addIfSupported(PgcIndexField.Year, year, Year.getList(type))
            addIfSupported(PgcIndexField.ReleaseDate, releaseDate, ReleaseDate.getList(type))
            addIfSupported(PgcIndexField.Style, style, Style.getList(type))
        }

    internal fun with(value: PgcIndexParam): PgcIndexFilters =
        when (value) {
            is IndexOrder -> copy(order = value)
            is IndexOrderType -> copy(direction = value)
            is SeasonVersion -> copy(version = value)
            is SpokenLanguage -> copy(language = value)
            is Area -> copy(area = value)
            is IsFinish -> copy(finish = value)
            is Copyright -> copy(copyright = value)
            is SeasonStatus -> copy(status = value)
            is SeasonMonth -> copy(month = value)
            is Producer -> copy(producer = value)
            is Year -> copy(year = value)
            is ReleaseDate -> copy(releaseDate = value)
            is Style -> copy(style = value)
            else -> this
        }
}

internal enum class PgcIndexField(
    val title: String,
) {
    Order("排序"),
    Direction("顺序"),
    Version("类型"),
    Language("配音"),
    Area("地区"),
    Finish("完结状态"),
    Copyright("版权"),
    Status("付费状态"),
    Month("季度"),
    Producer("出品方"),
    Year("年份"),
    ReleaseDate("上映年份"),
    Style("风格"),
}

internal data class PgcIndexFilterRow(
    val field: PgcIndexField,
    val current: PgcIndexParam,
    val options: List<PgcIndexParam>,
)

private fun MutableList<PgcIndexFilterRow>.addIfSupported(
    field: PgcIndexField,
    current: PgcIndexParam,
    options: List<PgcIndexParam>,
) {
    if (options.isNotEmpty()) add(PgcIndexFilterRow(field, current, options))
}

/** 标签对应既有请求枚举，避免旧版标签表缺少新年份或地区导致崩溃。 */
internal fun PgcIndexParam.displayName(): String = indexLabels.getValue(this)

private val indexLabels: Map<PgcIndexParam, String> =
    mapOf(
        IndexOrder.UpdateTime to "更新时间",
        IndexOrder.DanmakuCount to "弹幕数量",
        IndexOrder.PlayCount to "播放数量",
        IndexOrder.FollowCount to "追番人数",
        IndexOrder.Score to "最高评分",
        IndexOrder.StartTime to "开播时间",
        IndexOrder.PublishTime to "上映时间",
        IndexOrderType.Desc to "降序",
        IndexOrderType.Asc to "升序",
        SeasonVersion.All to "全部",
        SeasonVersion.FeatureFilm to "正片",
        SeasonVersion.Movies to "电影",
        SeasonVersion.Other to "其他",
        SpokenLanguage.All to "全部",
        SpokenLanguage.OriginalSoundtrack to "原声",
        SpokenLanguage.ChineseDubbing to "中文配音",
        Area.All to "全部",
        Area.MainlandChina to "中国大陆",
        Area.Japan to "日本",
        Area.America to "美国",
        Area.Britain to "英国",
        Area.Other to "其他",
        Area.ChinaHongKongTaiwan to "中国港台",
        Area.Korea to "韩国",
        Area.France to "法国",
        Area.Thailand to "泰国",
        Area.Spain to "西班牙",
        Area.Germany to "德国",
        Area.Italy to "意大利",
        IsFinish.All to "全部",
        IsFinish.Finished to "完结",
        IsFinish.Serialization to "连载",
        Copyright.All to "全部",
        Copyright.Exclusive to "独家",
        Copyright.Other to "其他",
        SeasonStatus.All to "全部",
        SeasonStatus.Free to "免费",
        SeasonStatus.Paid to "付费",
        SeasonStatus.Prime to "大会员",
        SeasonMonth.All to "全部",
        SeasonMonth.January to "1月",
        SeasonMonth.April to "4月",
        SeasonMonth.July to "7月",
        SeasonMonth.October to "10月",
        Producer.All to "全部",
        Producer.BBC to "BBC",
        Producer.NHK to "NHK",
        Producer.SKY to "SKY",
        Producer.CCTV to "央视",
        Producer.ITV to "ITV",
        Producer.HistoryChannel to "历史频道",
        Producer.DiscoveryChannel to "探索频道",
        Producer.SatelliteTV to "卫视",
        Producer.SelfMade to "自制",
        Producer.ZDF to "ZDF",
        Producer.Cooperation to "合作机构",
        Producer.DomesticOther to "国内其他",
        Producer.ForeignOther to "国外其他",
        Producer.NationalGeographic to "国家地理",
        Producer.Sony to "索尼",
        Producer.Universal to "环球",
        Producer.Paramount to "派拉蒙",
        Producer.Warner to "华纳",
        Producer.Disney to "迪士尼",
        Producer.HBO to "HBO",
        Year.All to "全部",
        Year.Year2026 to "2026",
        Year.Year2025 to "2025",
        Year.Year2024 to "2024",
        Year.Year2023 to "2023",
        Year.Year2022 to "2022",
        Year.Year2021 to "2021",
        Year.Year2020 to "2020",
        Year.Year2019 to "2019",
        Year.Year2018 to "2018",
        Year.Year2017 to "2017",
        Year.Year2016 to "2016",
        Year.Year2015 to "2015",
        Year.Year2014_2010 to "2014-2010",
        Year.Year2009_2005 to "2009-2005",
        Year.Year2004_2000 to "2004-2000",
        Year.Year199x to "90年代",
        Year.Year198x to "80年代",
        Year.Earlier to "更早",
        ReleaseDate.All to "全部",
        ReleaseDate.Year2026 to "2026",
        ReleaseDate.Year2025 to "2025",
        ReleaseDate.Year2024 to "2024",
        ReleaseDate.Year2023 to "2023",
        ReleaseDate.Year2022 to "2022",
        ReleaseDate.Year2021 to "2021",
        ReleaseDate.Year2020 to "2020",
        ReleaseDate.Year2019 to "2019",
        ReleaseDate.Year2018 to "2018",
        ReleaseDate.Year2017 to "2017",
        ReleaseDate.Year2016 to "2016",
        ReleaseDate.Year2015_2010 to "2015-2010",
        ReleaseDate.Year2009_2005 to "2009-2005",
        ReleaseDate.Year2004_2000 to "2004-2000",
        ReleaseDate.Year199x to "90年代",
        ReleaseDate.Year198x to "80年代",
        ReleaseDate.Earlier to "更早",
        Style.All to "全部",
        Style.Movie to "电影",
        Style.Original to "原创",
        Style.Comic to "漫画改",
        Style.Novel to "小说改",
        Style.Game to "游戏改",
        Style.Animation to "动态漫",
        Style.Puppetry to "布袋戏",
        Style.HotBlood to "热血",
        Style.TimeTravel to "穿越",
        Style.Fantasy to "奇幻",
        Style.XuanHuan to "玄幻",
        Style.Fight to "战斗",
        Style.Funny to "搞笑",
        Style.Daily to "日常",
        Style.ScienceFiction to "科幻",
        Style.Moe to "萌系",
        Style.Healing to "治愈",
        Style.School to "校园",
        Style.Children to "少儿",
        Style.InstantNoodles to "泡面",
        Style.InLove to "恋爱",
        Style.Girl to "少女",
        Style.Magic to "魔法",
        Style.Adventure to "冒险",
        Style.History to "历史",
        Style.Fiction to "架空",
        Style.Mecha to "机战",
        Style.GodDemon to "神魔",
        Style.VoiceControl to "声控",
        Style.Sports to "运动",
        Style.Inspirational to "励志",
        Style.Music to "音乐",
        Style.Reasoning to "推理",
        Style.Club to "社团",
        Style.WisdomFight to "智斗",
        Style.Tearjerker to "催泪",
        Style.Food to "美食",
        Style.Idol to "偶像",
        Style.Maiden to "乙女",
        Style.Workplace to "职场",
        Style.AncientStyle to "古风",
        Style.Plot to "剧情",
        Style.Comedy to "喜剧",
        Style.Love to "爱情",
        Style.Action to "动作",
        Style.Terror to "恐怖",
        Style.Offense to "犯罪",
        Style.Thriller to "惊悚",
        Style.Suspense to "悬疑",
        Style.War to "战争",
        Style.Biography to "传记",
        Style.Family to "家庭",
        Style.Opera to "歌剧",
        Style.Documentary to "纪实",
        Style.Disaster to "灾难",
        Style.Humanities to "人文",
        Style.Technology to "科技",
        Style.Explore to "探险",
        Style.Universal to "通用",
        Style.CutePet to "萌宠",
        Style.Social to "社会",
        Style.Animal to "动物",
        Style.Nature to "自然",
        Style.Medical to "医疗",
        Style.Military to "军事",
        Style.Crime to "罪案",
        Style.Mystery to "神秘",
        Style.Travel to "旅行",
        Style.MartialArts to "武侠",
        Style.Youth to "青春",
        Style.City to "都市",
        Style.AncientCostume to "古装",
        Style.SpyWar to "谍战",
        Style.Classic to "经典",
        Style.Emotion to "情感",
        Style.Myth to "神话",
        Style.Age to "年代",
        Style.Rural to "农村",
        Style.CriminalInvestigation to "刑侦",
        Style.MilitaryLife to "军旅",
        Style.Interview to "访谈",
        Style.TalkShow to "脱口秀",
        Style.RealityShow to "真人秀",
        Style.Selection to "选秀",
        Style.Tourism to "旅游",
        Style.Concert to "演唱会",
        Style.ParentChild to "亲子",
        Style.EveningParty to "晚会",
        Style.Cultivate to "养成",
        Style.Culture to "文化",
        Style.SpecialEffects to "特摄",
        Style.ShortPlay to "短剧",
        Style.ShortFilm to "短片",
    )
