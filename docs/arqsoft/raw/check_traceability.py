import pathlib
import re
import subprocess
import sys

ROOTS = ("services/", "monolith/", "infra/", "performance/", "docs/")
VIEWS = "docs/arqsoft/views/"
REPO = pathlib.Path(__file__).resolve().parents[3]
DOCUMENT = REPO / "docs/arqsoft/traceability.md"


def cited_paths(text):
    paths = set()
    for token in re.findall(r"`([^`\s]+)`", text):
        path = token.rstrip("/")
        if "<" not in path:
            if path.startswith(ROOTS):
                paths.add(path)
            elif path.endswith(".png"):
                paths.add(VIEWS + path)
    return sorted(paths)


def exists(commit, path):
    result = subprocess.run(["git", "-C", str(REPO), "cat-file", "-e", f"{commit}:{path}"], capture_output=True)
    return result.returncode == 0


def found(commit, path):
    if exists(commit, path):
        return True
    return path.startswith("docs/") and exists("HEAD", path)


def main(commit):
    paths = cited_paths(DOCUMENT.read_text())
    missing = [path for path in paths if not found(commit, path)]
    for path in missing:
        print(f"missing at {commit}: {path}")
    print(f"{len(paths) - len(missing)} of {len(paths)} cited paths exist")
    return 1 if missing else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "HEAD"))
