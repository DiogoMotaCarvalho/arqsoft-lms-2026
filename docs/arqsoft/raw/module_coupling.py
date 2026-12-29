import re
import sys
from collections import defaultdict
from pathlib import Path

ROOT_PACKAGE = 'pt.psoft.g1.psoftg1'
IMPORT = re.compile(r'^import\s+(?:static\s+)?' + re.escape(ROOT_PACKAGE) + r'\.(\w+)\.', re.MULTILINE)


def main(source_dir):
    base = Path(source_dir) / ROOT_PACKAGE.replace('.', '/')
    modules = sorted(p.name for p in base.iterdir() if p.is_dir())
    matrix = defaultdict(int)
    for java in base.rglob('*.java'):
        source = java.relative_to(base).parts[0]
        for target in IMPORT.findall(java.read_text(encoding='utf-8')):
            if target != source:
                matrix[(source, target)] += 1
    print_matrix(modules, matrix)
    print_cycles(modules, matrix)


def print_matrix(modules, matrix):
    short = [m.replace('management', '') for m in modules]
    print('Rows import from columns (number of import statements).')
    print()
    print('| from \\ to | ' + ' | '.join(short) + ' |')
    print('|---|' + '---|' * len(modules))
    for source, label in zip(modules, short):
        cells = [str(matrix[(source, target)]) if matrix[(source, target)] else '' for target in modules]
        print(f'| {label} | ' + ' | '.join(cells) + ' |')


def print_cycles(modules, matrix):
    print()
    print('Bidirectional module pairs (direct cycles):')
    print()
    pairs = [(a, b) for i, a in enumerate(modules) for b in modules[i + 1:] if matrix[(a, b)] and matrix[(b, a)]]
    for a, b in pairs:
        print(f'- {a} <-> {b} ({matrix[(a, b)]} / {matrix[(b, a)]})')


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else 'monolith/src/main/java')
