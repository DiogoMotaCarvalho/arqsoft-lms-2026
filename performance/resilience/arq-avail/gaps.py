import gzip
import json
import re
import sys
from collections import defaultdict
from datetime import datetime

ERROR_LIMIT = 0.01
GAP_LIMIT_SECONDS = 5.0
FRACTION = re.compile(r'\.(\d+)')


def main(raw_path, events_path, unrelated):
    marks = read_marks(events_path)
    points = read_points(raw_path)
    print_errors(points, marks, unrelated)
    print_gaps(points, unrelated)


def read_marks(events_path):
    marks = []
    with open(events_path) as events:
        for line in events:
            parts = line.rstrip('\n').split(' ', 1)
            if len(parts) == 2 and parts[1].startswith('phase '):
                marks.append((parse(parts[0]), parts[1].split(' ')[1].rstrip(':')))
    return sorted(marks)


def read_points(raw_path):
    points = []
    opener = gzip.open if raw_path.endswith('.gz') else open
    with opener(raw_path, 'rt') as raw:
        for line in raw:
            entry = json.loads(line)
            if is_load_failure_point(entry):
                tags = entry['data']['tags']
                points.append((parse(entry['data']['time']), tags.get('path'), int(entry['data']['value'])))
    points.sort()
    return points


def is_load_failure_point(entry):
    return (entry.get('type') == 'Point' and entry.get('metric') == 'lms_failed'
            and entry['data']['tags'].get('phase') == 'load')


def parse(stamp):
    return datetime.fromisoformat(FRACTION.sub(micros, stamp.replace('Z', '+00:00'), count=1)).timestamp()


def micros(match):
    return '.' + match.group(1)[:6].ljust(6, '0')


def phase_of(moment, marks):
    passed = [phase for start, phase in marks if moment >= start]
    return passed[-1] if passed else 'before'


def print_errors(points, marks, unrelated):
    phases = ['before'] + [phase for _, phase in marks]
    counts = defaultdict(lambda: [0, 0])
    for moment, path, failed in points:
        phase = phase_of(moment, marks)
        for key in ((path, phase), (path, 'all'), ('all', phase), ('all', 'all')):
            counts[key][0] += failed
            counts[key][1] += 1
    paths = sorted({path for _, path, _ in points}) + ['all']
    columns = phases + ['all']
    print('| path | ' + ' | '.join(f'{c} errors' for c in columns) + ' |')
    print('|---|' + '---|' * len(columns))
    for path in paths:
        print(f'| {path} | ' + ' | '.join(cell(counts[(path, c)]) for c in columns) + ' |')
    print()
    total = counts[('all', 'all')]
    print(f'Overall error rate: {cell(total)}: {verdict(rate(total) <= ERROR_LIMIT)} (limit {ERROR_LIMIT:.0%})')
    if unrelated:
        subset = [0, 0]
        for path in unrelated:
            subset[0] += counts[(path, 'all')][0]
            subset[1] += counts[(path, 'all')][1]
        print(f'Unrelated paths ({", ".join(unrelated)}) error rate: {cell(subset)}: '
              f'{verdict(rate(subset) <= ERROR_LIMIT)} (limit {ERROR_LIMIT:.0%})')
    else:
        print('No unrelated paths selected')


def print_gaps(points, unrelated):
    print()
    print('| scope | longest interval without success (s) | starts at | verdict |')
    print('|---|---|---|---|')
    print(gap_row('all paths', points, lambda path: True))
    if unrelated:
        print(gap_row('unrelated paths', points, lambda path: path in unrelated))
    else:
        print('| unrelated paths | n/a | n/a | n/a |')


def gap_row(scope, points, selected):
    bounds = [points[0][0], points[-1][0]] if points else [0.0, 0.0]
    successes = [moment for moment, path, failed in points if selected(path) and failed == 0]
    edges = [bounds[0]] + successes + [bounds[1]]
    longest, longest_at = max((after - before, before) for before, after in zip(edges, edges[1:]))
    stamp = datetime.utcfromtimestamp(longest_at).strftime('%Y-%m-%dT%H:%M:%S.%fZ')
    return f'| {scope} | {longest:.3f} | {stamp} | {verdict(longest <= GAP_LIMIT_SECONDS)} |'


def cell(count):
    return f'{count[0]}/{count[1]} ({rate(count):.2%})' if count[1] else 'n/a'


def rate(count):
    return count[0] / count[1] if count[1] else 0.0


def verdict(ok):
    return 'met' if ok else 'NOT met'


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2], [p for p in (sys.argv[3] if len(sys.argv) > 3 else '').split(',') if p])
