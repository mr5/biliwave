#!/usr/bin/env python3
"""Summarize raw UI samples without conflating UI timings and video FPS."""
import argparse
import json
import math
from pathlib import Path
import statistics


def distribution(values: list[float]) -> dict:
    if not values:
        return {'median': None, 'min': None, 'max': None}
    return {'median': statistics.median(values), 'min': min(values), 'max': max(values)}


def percentile(values: list[float], percent: float) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    return ordered[max(0, math.ceil(len(ordered) * percent) - 1)]


def summarize(folder: Path) -> dict:
    samples = json.loads((folder / 'samples.json').read_text())
    result = {}
    for name in ['static', 'breathing', 'navigation']:
        rows = [sample for sample in samples if sample['scenario'] == name]
        if len(rows) != 3 or {r['iteration'] for r in rows} != {1, 2, 3}:
            raise ValueError(f'{folder}: incomplete or duplicate {name} iterations')
        frame_ms = [n / 1_000_000 for row in rows for n in row['frameTotalDurationNs']]
        result[name] = {
            'mainThreadCpuMs': distribution([r['mainThreadCpuMs'] for r in rows]),
            'mainThreadCpuMsPerSecond': distribution([r['mainThreadCpuMs'] / r['elapsedMs'] * 1000 for r in rows]),
            'processPssKb': distribution([r['processPssKb'] for r in rows]),
            'frameCountByIteration': [len(r['frameTotalDurationNs']) for r in rows],
            'pooledFrameTotalDurationMs': {f'p{p}': percentile(frame_ms, p / 100) for p in [50, 95, 99]},
        }
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('before', type=Path)
    parser.add_argument('after', type=Path)
    args = parser.parse_args()
    before_meta = json.loads((args.before / 'metadata.json').read_text())
    after_meta = json.loads((args.after / 'metadata.json').read_text())
    conditions = ['buildType', 'deviceSerial', 'deviceProperties', 'resolution', 'density', 'workload']
    mismatches = [key for key in conditions if before_meta[key] != after_meta[key]]
    if mismatches:
        raise ValueError(f'Incompatible comparison conditions: {mismatches}')
    print(json.dumps({
        'schemaVersion': 1,
        'conditionsMatch': True,
        'benchmarkSourceMatches': before_meta['benchmarkSourceSha256'] == after_meta['benchmarkSourceSha256'],
        'warning': 'Exploratory debug/emulator results; warmup/JIT drift and callback loss are not controlled. A changed benchmark source must be reviewed before comparison.',
        'before': summarize(args.before),
        'after': summarize(args.after),
    }, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
