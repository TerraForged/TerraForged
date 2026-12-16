import argparse
import json
import re
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument('--allow-cold', action='store_true')
parser.add_argument('directories', nargs='+', type=Path)
args = parser.parse_args()
previous = None
comparisons = []
warm_nonempty = 0
active_types = set()
for directory in args.directories:
    reports = {}
    for path in sorted(directory.glob('*.txt')):
        report = dict(line.split('=', 1) for line in path.read_text().splitlines())
        if report['status'] not in ('minecraft:carvers', 'minecraft:features'):
            raise AssertionError(f'{path}: unexpected snapshot stage')
        if report.get('mode') != 'snapshot' and report['evicted'] != 'true':
            raise AssertionError(f'{path}: requested entry was not evicted')
        if report['before'] != report['after']:
            raise AssertionError(f'{path}: reconstruction changed chunk state')
        if report['warm'] != 'absent' and report['warm'] != report['cold']:
            raise AssertionError(f'{path}: warm/cold metadata differ')
        if report['cold'] != report['perturbed']:
            raise AssertionError(f'{path}: heightmap perturbation changed metadata')
        if report['warm'] != report['retained']:
            raise AssertionError(f'{path}: eviction changed retained metadata')
        warm_nonempty += 'ResourceKey' in report['warm']
        active_types.update(re.findall(r':(GLOBAL|UNIQUE):[^;]*ResourceKey', report['warm']))
        reports[path.name] = (report['before'], report['cold'])
    if not reports:
        raise AssertionError(f'{directory}: no snapshots')
    if previous is not None:
        if reports.keys() != previous.keys():
            raise AssertionError('Requested chunk sets differ')
        differences = [key for key in reports if reports[key] != previous[key]]
        comparisons.append({'directory': str(directory), 'chunks': len(reports), 'different_chunks': differences})
        if differences:
            print(json.dumps(comparisons, indent=2))
            raise AssertionError('Stage state or cave metadata differs')
    previous = reports
if not warm_nonempty and not args.allow_cold:
    raise AssertionError('No nonempty warm cave metadata was tested')
print(json.dumps({'warm_nonempty_chunks': warm_nonempty, 'active_types': sorted(active_types), 'passed': True, 'comparisons': comparisons, 'chunks_per_run': len(previous)}, indent=2))
