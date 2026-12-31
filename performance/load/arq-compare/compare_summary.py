import csv
import gzip
import json
import os
import re
import statistics
import sys
from collections import defaultdict
from datetime import datetime
from pathlib import Path

P95_LIMIT_MS = 500.0
ERROR_LIMIT = 0.01
PATHS = ['book_by_isbn', 'books_by_title', 'login', 'create_lending', 'return_lending']
CONFLICT = '409'
STEP_SECONDS = float(os.environ.get('STEP_SECONDS', '60'))
WINDOWS = {'hold': (120.0, 420.0), 'low': (450.0, 750.0)}
UNITS = {'B': 1, 'KiB': 1024, 'MiB': 1024 ** 2, 'GiB': 1024 ** 3, 'kB': 1000, 'MB': 1000 ** 2, 'GB': 1000 ** 3}


def main(campaign_dir, mode):
    runs = sorted(run for run in Path(campaign_dir).glob('run-*') if run.is_dir())
    print(f'# {Path(campaign_dir).parent.name}/{Path(campaign_dir).name}')
    print()
    print(f'Runs: {len(runs)}. Warm-up requests are excluded. Values: median (min to max) over the runs.')
    print()
    if mode == 'knee':
        print_knee(runs)
    else:
        print_peak(runs)
    print_stats(runs)


def read_points(raw_path):
    start = None
    with gzip.open(raw_path, 'rt') as raw:
        for line in raw:
            entry = json.loads(line)
            if entry.get('type') == 'Point' and is_measured(entry):
                moment = parse_time(entry['data']['time'])
                start = moment if start is None else start
                yield entry, (moment - start).total_seconds()


def is_measured(entry):
    tags = entry['data'].get('tags', {})
    return tags.get('phase') == 'load' or (entry['metric'] == 'dropped_iterations' and tags.get('scenario') != 'warmup')


def parse_time(text):
    match = re.match(r'([^.Z+]*)(?:\.(\d+))?(.*)', text)
    fraction = (match.group(2) or '').ljust(6, '0')[:6]
    return datetime.fromisoformat(f'{match.group(1)}.{fraction}{match.group(3).replace("Z", "+00:00")}')


def run_metrics(run_dir):
    durations = defaultdict(list)
    failures = defaultdict(lambda: [0, 0])
    rejected = [0, 0]
    elapsed = 0.0
    for entry, offset in read_points(run_dir / 'raw.json.gz'):
        tags = entry['data']['tags']
        value = entry['data']['value']
        path = tags.get('path')
        keys = bucket_keys(path, step_key(tags), window_of(offset))
        if entry['metric'] == 'http_req_duration' and path in PATHS:
            elapsed = max(elapsed, offset)
            for key in keys:
                durations[key].append(value)
        elif entry['metric'] == 'lms_failed':
            for key in keys:
                failures[key][0] += int(value)
                failures[key][1] += 1
        elif entry['metric'] == 'dropped_iterations':
            durations[('dropped', tags.get('scenario'))].append(value)
        elif entry['metric'] == 'http_reqs' and path in PATHS:
            durations[('status', step_key(tags), tags.get('status'))].append(value)
            durations[('status', window_of(offset), tags.get('status'))].append(value)
            if tags.get('status') == CONFLICT:
                for key in keys:
                    failures[key][0] += 1
            else:
                pass
        elif entry['metric'] == 'lms_lending_rejected':
            rejected[0] += int(value)
            rejected[1] += 1
        else:
            pass
    return durations, failures, rejected, max(1.0, elapsed)


def bucket_keys(path, step, window):
    return [('load', 'all'), ('load', path), step, (step, path), (window, 'all'), (window, path)]


def window_of(offset):
    for name, (start, end) in WINDOWS.items():
        if start <= offset < end:
            return name
        else:
            pass
    return 'transition'


def step_key(tags):
    return (tags.get('step'), tags.get('target_rate'))


def percentile(values, fraction):
    if values:
        ordered = sorted(values)
        return ordered[min(len(ordered) - 1, int(round(fraction * (len(ordered) - 1))))]
    else:
        return float('nan')


def rate(bucket):
    return bucket[0] / bucket[1] if bucket[1] else float('nan')


def spread(values, digits=1):
    clean = [v for v in values if v == v]
    if clean:
        return f'{statistics.median(clean):.{digits}f} ({min(clean):.{digits}f} to {max(clean):.{digits}f})'
    else:
        return 'n/a'


def print_peak(runs):
    metrics = [run_metrics(run) for run in runs]
    print_window(metrics, 'hold', 'Hold at 1.5 × Y (120 s to 420 s after the warm-up)', WINDOWS['hold'])
    print_window(metrics, 'low', 'Hold at 0.2 × Y (450 s to 750 s after the warm-up)', WINDOWS['low'])
    print_window(metrics, 'load', 'Whole load phase (rise, peak, fall and low)', (0.0, None))
    print(f'Lendings answered 403 or 409 with a body (%): {spread([100 * rate(m[2]) for m in metrics], 2)}. A 409 is an integrity or version conflict and is counted as an error in the tables; a 403 with a body is a business rule and is counted as served.')
    print()


def print_window(metrics, window, heading, bounds):
    print(f'## {heading}')
    print()
    print('| Path | Requests | p50 ms | p95 ms | p99 ms | Errors % |')
    print('|---|---|---|---|---|---|')
    for path in ['all'] + PATHS:
        key = (window, path)
        print(f'| {path} | {spread([len(m[0][key]) for m in metrics], 0)} '
              f'| {spread([percentile(m[0][key], 0.50) for m in metrics])} '
              f'| {spread([percentile(m[0][key], 0.95) for m in metrics])} '
              f'| {spread([percentile(m[0][key], 0.99) for m in metrics])} '
              f'| {spread([100 * rate(m[1][key]) for m in metrics], 2)} |')
    print()
    print(f'Throughput (requests per second): {spread([len(m[0][(window, "all")]) / seconds(bounds, m[3]) for m in metrics])}')
    print()


def seconds(bounds, elapsed):
    return bounds[1] - bounds[0] if bounds[1] is not None else elapsed


def print_knee(runs):
    knees = []
    latency_knees = []
    for run in runs:
        durations, failures, _, _ = run_metrics(run)
        steps = sorted((key for key in durations if is_step(key)), key=lambda k: int(k[0]))
        knee = None
        latency_knee = None
        print(f'## {run.name}')
        print()
        print('| Step | Target it/s | Requests | Achieved req/s | Dropped iterations | Statuses | p95 ms | Errors % | Over the limits |')
        print('|---|---|---|---|---|---|---|---|---|')
        for key in steps:
            over = percentile(durations[key], 0.95) > P95_LIMIT_MS or rate(failures[key]) > ERROR_LIMIT
            if over and knee is None:
                knee = int(key[1])
            else:
                pass
            if percentile(durations[key], 0.95) > P95_LIMIT_MS and latency_knee is None:
                latency_knee = int(key[1])
            else:
                pass
            statuses = ' '.join(f'{k[2]}:{len(v)}' for k, v in sorted(durations.items(), key=lambda item: str(item[0])) if k[0] == 'status' and k[1] == key)
            print(f'| {key[0]} | {key[1]} | {len(durations[key])} | {len(durations[key]) / STEP_SECONDS:.1f} '
                  f'| {sum(durations[("dropped", f"step_{int(key[0]):02d}")]):.0f} | {statuses} | {percentile(durations[key], 0.95):.0f} '
                  f'| {100 * rate(failures[key]):.2f} | {"yes" if over else "no"} |')
        print()
        knees.append(knee)
        latency_knees.append(latency_knee)
    reached = [k for k in knees if k is not None]
    print(f'Latency-only knee per run (p95 > 500 ms, errors ignored): {", ".join(str(k) if k is not None else "not reached" for k in latency_knees)}')
    print()
    print(f'Knee per run: {", ".join(str(k) if k is not None else "not reached" for k in knees)}')
    print()
    print(f'Y (median knee): {statistics.median(reached) if len(reached) == len(knees) and reached else "not reached in every run"}')
    print()


def is_step(key):
    return isinstance(key, tuple) and len(key) == 2 and isinstance(key[0], str) and key[0].isdigit() and isinstance(key[1], str) and key[1].isdigit()


def print_stats(runs):
    cpu = defaultdict(list)
    memory = defaultdict(list)
    for run in runs:
        stats_path = run / 'stats.csv'
        if stats_path.exists():
            with open(stats_path) as stats:
                for row in csv.DictReader(stats):
                    service = row['container'].split('.')[0]
                    cpu[service].append(float(row['cpu_percent'].rstrip('%') or 0))
                    memory[service].append(to_mib(row['mem_usage'].split('/')[0].strip()))
        else:
            print(f'No stats.csv in {run.name}')
    print('| Service | Samples | Mean CPU % | Max CPU % | Mean memory MiB | Max memory MiB |')
    print('|---|---|---|---|---|---|')
    for service in sorted(cpu):
        print(f'| {service} | {len(cpu[service])} | {statistics.mean(cpu[service]):.1f} | {max(cpu[service]):.1f} '
              f'| {statistics.mean(memory[service]):.0f} | {max(memory[service]):.0f} |')
    print()
    print(f'Total of the mean CPU % over the services: {sum(statistics.mean(v) for v in cpu.values()):.1f}')


def to_mib(text):
    match = re.match(r'([\d.]+)\s*([A-Za-z]+)', text)
    return float(match.group(1)) * UNITS.get(match.group(2), 1) / 1024 ** 2 if match else float('nan')


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else 'peak')
