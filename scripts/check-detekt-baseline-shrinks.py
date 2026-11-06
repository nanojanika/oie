#!/usr/bin/env python3
"""Checks that no commit in a range adds a detekt baseline entry.

Every non-merge commit that changes config/detekt/detekt-baseline.xml is compared with the last earlier
version of the file; a commit that creates it for the first time is skipped, and one that re-creates
it after a deletion is compared with the version before the deletion. detekt's ID is the whole
signature, so a class or object that gains a supertype, or a function whose parameters change, gets
a new ID without new debt. The rename rule (first for classes, then also for
functions and objects) lets such an ID be swapped one for one in the same commit: an added ID passes
only when the commit removes one with the same rule, file and declaration name.

The declaration name is kind-tagged and includes the containing classes: the `fun` name with its
receiver for a function, the class or object name (without type parameters or supertypes) for a
class-level ID, the property name for a property ID (whatever KDoc detekt kept in front of it). A `LongParameterList` ID holds only the parameter list, so its names are the
functions or constructors whose source carries that list at that side of the commit; detekt gives
declarations with the same list one ID, so such an ID stands for each of them. The source is looked
up by the ID's file name (and its first containing class when it has one); an ID whose name cannot
be found, such as a file-level `TooManyFunctions` ID, is compared whole.

The baseline moved from pollen's module (pollen/detekt-baseline.xml) to config/detekt/ when that module was removed, and
was regenerated there for shared's production source sets and androidApp's main (SOURCE_ROOTS); the commit that
creates it at the new path is skipped as a first version, and every later one may only lose entries.

Usage: python3 scripts/check-detekt-baseline-shrinks.py BASE_SHA HEAD_SHA   (exit 0 = no new entry)
Run by .github/workflows/ci.yml; tested by scripts/test_check_detekt_baseline_shrinks.py.
"""
import re
import subprocess
import sys
from collections import Counter
from html import unescape

BASELINE = "config/detekt/detekt-baseline.xml"
SOURCE_ROOTS = (
    "shared/src/commonMain/kotlin/",
    "shared/src/androidMain/kotlin/",
    "shared/src/iosMain/kotlin/",
    "androidApp/src/main/kotlin/",
)

_COMMENT = re.compile(r"<!--.*?-->", re.S)
_ID = re.compile(r"<ID>(.*?)</ID>", re.S)
_CONTAINER = re.compile(r"([A-Za-z_]\w*)\$")
_IDENT = r"(?:`[^`]+`|[A-Za-z_]\w*)"
_CLASS_LEVEL = re.compile(rf"({_IDENT})\s*(?:<.*?>)?(?:\s*:\s*.*)?", re.S)
_FUN = re.compile(r"(?:^|\s)fun\s+")
_BLOCK_COMMENT = re.compile(r"/\*.*?\*/", re.S)
_PROPERTY = re.compile(rf"^(?:(?:@[\w.]+(?:\([^()]*\))?|private|internal|protected|public|const|override|lateinit)\s+)*(?:val|var)\s+({_IDENT})")
_TAIL_CLASS = re.compile(
    rf"\b(?:class|object)\s+({_IDENT})\s*(?:<[^()]*>)?\s*"
    r"(?:(?:@[\w.]+(?:\([^()]*\))?\s*|(?:private|internal|protected|public)\s+)*constructor\s*)?$"
)


def baseline_ids(xml):
    return Counter(m.strip() for m in _ID.findall(_COMMENT.sub("", xml)))


def split_id(baseline_id):
    rule, sep, rest = baseline_id.partition(":")
    if not sep or "$" not in rest:
        return None
    file, _, sig = rest.partition("$")
    containers = []
    while True:
        m = _CONTAINER.match(sig)
        if not m:
            break
        containers.append(m.group(1))
        sig = sig[m.end():]
    return rule, file, tuple(containers), unescape(sig)


def _skip_type_parameters(text):
    text = text.lstrip()
    if not text.startswith("<"):
        return text
    depth = 0
    for i, ch in enumerate(text):
        if ch == "<":
            depth += 1
        elif ch == ">" and text[i - 1] != "-":
            depth -= 1
            if depth == 0:
                return text[i + 1:].lstrip()
    return text


def _parameter_list_start(head):
    angle = paren = 0
    for i, ch in enumerate(head):
        if ch == "<":
            angle += 1
        elif ch == ">" and head[i - 1] != "-" and angle:
            angle -= 1
        elif ch == "(":
            before = head[:i].rstrip()
            if angle == 0 and paren == 0 and before and (before[-1].isalnum() or before[-1] in "_`"):
                return i
            paren += 1
        elif ch == ")":
            paren -= 1
    return -1


def _function_head(text):
    rest = _skip_type_parameters(text)
    start = _parameter_list_start(rest)
    if start == -1:
        return None, -1
    m = re.search(rf"(?:^|(.*)\.)\s*({_IDENT})\s*$", rest[:start], re.S)
    if not m:
        return None, -1
    receiver = re.sub(r"\s+", "", m.group(1) or "")
    name = f"{receiver}.{m.group(2)}" if receiver else m.group(2)
    return ("fun", name), len(text) - len(rest) + start


def _function_name(sig):
    m = _FUN.search(sig)
    return _function_head(sig[m.end():])[0] if m else None


def _tail_name(before):
    funs = list(re.finditer(r"\bfun\s+", before))
    if funs:
        tail = before[funs[-1].end():]
        name, start = _function_head(tail + "(")
        if name and start == len(tail):
            return name
    m = _TAIL_CLASS.search(before)
    return ("class", m.group(1)) if m else None


def names_from_source(sig, sources):
    needle = re.sub(r"\s+", " ", sig).strip()
    names = set()
    for text in sources:
        flat = re.sub(r"\s+", " ", text)
        start = flat.find(needle)
        while start != -1:
            name = _tail_name(flat[:start].rstrip())
            if name:
                names.add(name)
            start = flat.find(needle, start + 1)
    return sorted(names) or None


def declaration_keys(baseline_id, sources_for=lambda file, containers: []):
    parts = split_id(baseline_id)
    if parts is None:
        return [baseline_id]
    rule, file, containers, sig = parts
    if sig.startswith("("):
        names = names_from_source(sig, sources_for(file, containers))
    elif _FUN.search(sig):
        names = [_function_name(sig)]
    elif _PROPERTY.match(_BLOCK_COMMENT.sub("", sig).strip()):
        names = [("val", _PROPERTY.match(_BLOCK_COMMENT.sub("", sig).strip()).group(1))]
    else:
        m = _CLASS_LEVEL.fullmatch(sig)
        names = [("class", m.group(1))] if m else None
    if not names or None in names:
        return [baseline_id]
    return [(rule, file, containers, name) for name in names]


def new_debt(old_ids, new_ids, old_sources=lambda f, c: [], new_sources=lambda f, c: []):
    def keys(ids, sources):
        per_id = {i: declaration_keys(i, sources) for i in ids}
        return per_id, Counter(k for i, n in ids.items() for k in per_id[i] for _ in range(n))

    _, old_count = keys(old_ids, old_sources)
    new_keys, new_count = keys(new_ids, new_sources)
    excess = new_count - old_count
    added = new_ids - old_ids
    debt = []
    for baseline_id in sorted(added):
        for _ in range(added[baseline_id]):
            owed = [k for k in new_keys[baseline_id] if excess[k] > 0]
            if owed:
                debt.append(baseline_id)
                for k in owed:
                    excess[k] -= 1
    return debt


def _git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True, errors="replace").stdout


def _exists(rev, path):
    return bool(_git("ls-tree", rev, "--", path).strip())


def _sources(rev):
    paths = [p for p in _git("ls-tree", "-r", "--name-only", rev, "--", *SOURCE_ROOTS).splitlines() if p.endswith(".kt")]
    cache = {}

    def sources_for(file, containers):
        if file not in cache:
            cache[file] = [_git("show", f"{rev}:{p}") for p in paths if p.rsplit("/", 1)[-1] == file]
        texts = cache[file]
        if containers and len(texts) > 1:
            declares = re.compile(rf"\b(?:class|object|interface)\s+{re.escape(containers[0])}\b")
            texts = [t for t in texts if declares.search(t)]
        return texts

    return sources_for


def _previous_version(commit):
    for rev in _git("rev-list", f"{commit}^", "--", BASELINE).split():
        if _exists(rev, BASELINE):
            return rev
    return None


def check_range(base, head):
    status = 0
    for c in _git("rev-list", "--reverse", "--no-merges", f"{base}..{head}", "--", BASELINE).split():
        subject = _git("log", "-1", "--format=%h %s", c).strip()
        previous = _previous_version(c)
        if previous is None:
            print(f"skipped (creates the baseline) {subject}")
            continue
        old = baseline_ids(_git("show", f"{previous}:{BASELINE}"))
        new = baseline_ids(_git("show", f"{c}:{BASELINE}")) if _exists(c, BASELINE) else Counter()
        new_sources = _sources(c)
        debt = new_debt(old, new, _sources(f"{c}^"), new_sources)
        if debt:
            print(f"::error file={BASELINE}::{subject} adds baseline entries; shrink the code instead")
            for baseline_id in debt:
                unnamed = declaration_keys(baseline_id, new_sources) == [baseline_id]
                print(baseline_id + ("   (no declaration name found, so compared whole)" if unnamed else ""))
            status = 1
        else:
            print(f"ok {subject}")
    return status


def main(argv):
    if len(argv) != 3:
        print(__doc__, file=sys.stderr)
        return 2
    try:
        return check_range(argv[1], argv[2])
    except subprocess.CalledProcessError as e:
        print(f"::error file={BASELINE}::baseline check could not read git: {' '.join(e.cmd)}: {e.stderr.strip()}")
        return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
