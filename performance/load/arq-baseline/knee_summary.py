import json
import sys
from collections import defaultdict

P95_LIMIT_MS = 500.0
ERROR_LIMIT = 0.01
PATHS = ['book_by_isbn', 'books_by_title', 'create_lending']


def main(raw_path):
    durations = defaultdict(list)
    failures = defaultdict(lambda: [0, 0])
    with open(raw_path) as raw:
        for line in raw:
            collect(json.loads(line), durations, failures)
    print_table(durations, failures)


def collect(entry, durations, failures):
    if entry.get('type') == 'Point':
        tags = entry['data'].get('tags', {})
        step = tags.get('step')
        path = tags.get('path')
        if step not in (None, 'warmup') and path in PATHS:
            add_point(entry['metric'], entry['data']['value'], (int(step), tags.get('target_rate')), path, durations, failures)


def add_point(metric, value, key, path, durations, failures):
    if metric == 'http_req_duration':
        durations[key].append(value)
        durations[key + (path,)].append(value)
    elif metric == 'lms_failed':
        for bucket in (key, key + (path,)):
            failures[bucket][0] += int(value)
            failures[bucket][1] += 1


def p95(values):
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, int(round(0.95 * (len(ordered) - 1))))] if ordered else float('nan')


def error_rate(bucket):
    return bucket[0] / bucket[1] if bucket[1] else float('nan')


def print_table(durations, failures):
    steps = sorted(key for key in durations if len(key) == 2)
    header = '| step | target rps | requests | p95 ms | errors | ' + ' | '.join(f'{p} p95 ms / errors' for p in PATHS) + ' | over limit |'
    print(header)
    print('|' + '---|' * (6 + len(PATHS)))
    knee = None
    for key in steps:
        over = p95(durations[key]) > P95_LIMIT_MS or error_rate(failures[key]) > ERROR_LIMIT
        if over and knee is None:
            knee = key[1]
        cells = [f'{p95(durations[key + (p,)]):.0f} / {error_rate(failures[key + (p,)]):.2%}' for p in PATHS]
        print(f'| {key[0]} | {key[1]} | {len(durations[key])} | {p95(durations[key]):.0f} | {error_rate(failures[key]):.2%} | ' + ' | '.join(cells) + f' | {"yes" if over else "no"} |')
    print()
    print(f'Y (first target rate over the limits): {knee if knee is not None else "not reached"}')


if __name__ == '__main__':
    main(sys.argv[1])
