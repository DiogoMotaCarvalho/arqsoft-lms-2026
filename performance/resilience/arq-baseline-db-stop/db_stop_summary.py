import json
import sys
from collections import defaultdict
from datetime import datetime

GROUPS = ['books', 'books_search', 'authors', 'readers', 'lendings', 'auth']
PHASES = ['before', 'outage', 'recovery']


def main(raw_path, events_path):
    stop, start = read_marks(events_path)
    counts = defaultdict(lambda: [0, 0])
    with open(raw_path) as raw:
        for line in raw:
            collect(json.loads(line), stop, start, counts)
    print_table(counts)


def read_marks(events_path):
    marks = {}
    with open(events_path) as events:
        for line in events:
            parts = line.split(' ', 2)
            if len(parts) > 2 and parts[1] in ('db',):
                marks[parts[2].split(':')[0]] = parse(parts[0])
    return marks['stop'], marks['start']


def parse(stamp):
    return datetime.fromisoformat(stamp.replace('Z', '+00:00')).timestamp()


def collect(entry, stop, start, counts):
    if entry.get('type') == 'Point' and entry['metric'] == 'lms_failed':
        group = entry['data']['tags'].get('group')
        moment = parse(entry['data']['time'][:19] + 'Z')
        phase = 'before' if moment < stop else ('outage' if moment < start else 'recovery')
        counts[(group, phase)][0] += int(entry['data']['value'])
        counts[(group, phase)][1] += 1


def print_table(counts):
    print('| group | ' + ' | '.join(f'{p} errors' for p in PHASES) + ' |')
    print('|---|' + '---|' * len(PHASES))
    for group in GROUPS:
        cells = []
        for phase in PHASES:
            failed, total = counts[(group, phase)]
            cells.append(f'{failed}/{total} ({failed / total:.1%})' if total else 'n/a')
        print(f'| {group} | ' + ' | '.join(cells) + ' |')


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
