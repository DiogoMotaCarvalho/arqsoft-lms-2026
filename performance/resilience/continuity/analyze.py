import gzip
import json
import re
import sys
from datetime import datetime

ERROR_LIMIT = 0.01
GAP_LIMIT_SECONDS = 5.0
RECOVERY_LIMIT_SECONDS = 60.0
FAILED_CHECKS_BEFORE_ROLLBACK = 3
UPDATE_IN_PROGRESS = {'updating', 'rollback_started', 'paused', 'rollback_paused'}
FRACTION = re.compile(r'\.(\d+)')
STREAK = re.compile(r'"FailingStreak":(\d+)')


def main(scenario, raw_path, events_path, tasks_path):
    events = read_events(events_path)
    points = read_points(raw_path)
    result = {'scenario': scenario}
    result.update(errors(points, events))
    result.update(longest_gap(points, events))
    result.update(recovery(events))
    result.update(rollback(events, tasks_path))
    result['verdict'] = verdict(scenario, result)
    print(json.dumps(result, sort_keys=True))


def read_events(events_path):
    events = []
    with open(events_path) as source:
        for line in source:
            parts = line.split()
            if len(parts) >= 2:
                events.append((float(parts[0]), parts[1], ' '.join(parts[2:])))
    offset = sum(float(value) for _, name, value in events if name == 'clock-offset')
    return sorted((moment + offset, name, value) for moment, name, value in events)


def read_points(raw_path):
    points = []
    opener = gzip.open if raw_path.endswith('.gz') else open
    with opener(raw_path, 'rt') as raw:
        for line in raw:
            entry = json.loads(line)
            if is_load_failure_point(entry):
                points.append((parse(entry['data']['time']), int(entry['data']['value'])))
    points.sort()
    return points


def is_load_failure_point(entry):
    return (entry.get('type') == 'Point' and entry.get('metric') == 'http_req_failed'
            and entry['data']['tags'].get('phase') == 'load')


def parse(stamp):
    return datetime.fromisoformat(FRACTION.sub(microseconds, stamp.replace('Z', '+00:00'))).timestamp()


def microseconds(fraction):
    return '.' + fraction.group(1)[:6].ljust(6, '0')


def first(events, name):
    moments = [moment for moment, event, _ in events if event == name]
    return moments[0] if moments else None


def errors(points, events):
    inject = first(events, 'inject')
    failed = sum(value for _, value in points)
    after = [value for moment, value in points if inject is not None and moment >= inject]
    return {
        'requests': len(points),
        'failed': failed,
        'error_rate': failed / len(points) if points else None,
        'requests_after_inject': len(after),
        'failed_after_inject': sum(after),
    }


def longest_gap(points, events):
    inject = first(events, 'inject') or 0.0
    successes = [moment for moment, value in points if value == 0]
    gap = 0.0
    start = None
    for previous, current in zip(successes, successes[1:]):
        if current - previous > gap:
            gap = current - previous
            start = previous
    return {
        'longest_gap_seconds': round(gap, 3),
        'longest_gap_start_after_inject_seconds': round(start - inject, 3) if start is not None else None,
    }


def recovery(events):
    inject = first(events, 'inject')
    replicas = int(next((value for _, name, value in events if name == 'replicas'), '0'))
    healthy = replicas
    state = 'none'
    disturbed = False
    recovered = None
    lowest = replicas
    for moment, name, value in events:
        if name == 'healthy':
            healthy = int(value)
        elif name == 'update-state':
            state = value
        else:
            pass
        if inject is not None and moment >= inject and recovered is None:
            disturbed = disturbed or healthy < replicas or state in UPDATE_IN_PROGRESS
            lowest = min(lowest, healthy)
            if disturbed and healthy >= replicas and state not in UPDATE_IN_PROGRESS:
                recovered = moment
            else:
                pass
        else:
            pass
    return {
        'replicas': replicas,
        'lowest_healthy_after_inject': lowest,
        'recovery_seconds': round(recovered - inject, 3) if recovered is not None and inject is not None else None,
    }


def rollback(events, tasks_path):
    images = [value for _, name, value in events if name == 'image']
    states = [value for _, name, value in events if name == 'update-state']
    streaks = []
    if tasks_path:
        with open(tasks_path) as tasks:
            streaks = [int(value) for value in STREAK.findall(tasks.read())]
    else:
        pass
    return {
        'final_update_state': states[-1] if states else None,
        'image_restored': images[0] == images[-1] if len(images) >= 2 else None,
        'max_failing_streak': max(streaks) if streaks else None,
        'rollback_started_after_inject_seconds': since_inject(events, 'rollback_started'),
        'rollback_completed_after_inject_seconds': since_inject(events, 'rollback_completed'),
    }


def since_inject(events, state):
    inject = first(events, 'inject')
    moments = [moment for moment, name, value in events
               if name == 'update-state' and value == state and inject is not None and moment >= inject]
    return round(moments[0] - inject, 3) if moments else None


def verdict(scenario, result):
    continuity = (result['error_rate'] is not None and result['error_rate'] <= ERROR_LIMIT
                  and result['longest_gap_seconds'] <= GAP_LIMIT_SECONDS)
    recovered = result['recovery_seconds'] is not None and result['recovery_seconds'] <= RECOVERY_LIMIT_SECONDS
    rolled_back = (result['final_update_state'] == 'rollback_completed' and result['image_restored'] is not False
                   and (result['max_failing_streak'] or 0) >= FAILED_CHECKS_BEFORE_ROLLBACK)
    passed = {
        'update': continuity,
        'kill': continuity and recovered,
        'rollback': rolled_back,
    }
    return 'pass' if passed.get(scenario, False) else 'fail'


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4] if len(sys.argv) > 4 else '')
