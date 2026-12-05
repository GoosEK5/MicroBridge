#!/usr/bin/env python3
"""
Translations for MicBridge (3.0).

The Ukrainian text stays in the code as the key, like gettext: tr("Текст") in Kotlin, Tr.T("Текст") in C#,
{local:Loc 'Текст'} in XAML. Substitutions are {0}, {1}...: tr("«{0}» підключено", name).
All translations live in i18n/strings.json: { "Ukrainian": {"en": ..., "es": ..., "zh": ...}, ... }.

  python3 tools/i18n.py check   — every text in the code has all three translations (run in CI)
  python3 tools/i18n.py keys    — lists the texts in the code
  python3 tools/i18n.py wrap    — one-off: wraps the bare Ukrainian strings in the code (used once for 3.0)
"""
import glob
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LANGS = ("en", "es", "zh")
CYR = re.compile("[А-Яа-яІіЇїЄєҐґ]")
TABLE = os.path.join(ROOT, "i18n", "strings.json")

# literals that must stay as they are (data, not interface text)
KEEP_KT = {
    "AppSettings.kt": {"ПК"},  # the default name of a saved PC, stored in settings
    "Lang.kt": {"Українська"},  # language names stay in their own language
}
# the attribution stays in Ukrainian in every language (agreed with the author)
KEEP_ALL = {"Створено з допомогою Claude (Anthropic)", "Створено з допомогою Claude (Anthropic)."}
KEEP_CS = {
    "Translator.cs": {"Українська"},
}


def kotlin_files():
    return sorted(glob.glob(os.path.join(ROOT, "android/app/src/main/java/**/*.kt"), recursive=True))


def cs_files():
    return sorted(f for f in glob.glob(os.path.join(ROOT, "windows/MicBridge/**/*.cs"), recursive=True)
                  if "/obj/" not in f and "/bin/" not in f and not f.endswith("SelfTest.cs"))


def xaml_files():
    return sorted(f for f in glob.glob(os.path.join(ROOT, "windows/MicBridge/**/*.xaml"), recursive=True) if "/obj/" not in f)


# ---------------------------------------------------------------- tokenizing string literals

def literals(src, kotlin):
    """Yields (start, end, body, interpolated) for every "..." literal outside comments.
    Kotlin: templates $x / ${...}. C#: $"..." with {expr}; @"..." verbatim strings are not used here."""
    i, n = 0, len(src)
    while i < n:
        c = src[i]
        if src.startswith("//", i):
            i = src.find("\n", i)
            i = n if i < 0 else i
            continue
        if src.startswith("/*", i):
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
            continue
        if c == "'" :
            # char literal: skip 'x', '\n', '\''
            j = i + 1
            if j < n and src[j] == "\\":
                j += 2
            else:
                j += 1
            if j < n and src[j] == "'":
                i = j + 1
                continue
            i += 1
            continue
        if c == '"':
            interp = (not kotlin) and i > 0 and src[i - 1] == "$"
            start = i - 1 if interp else i
            j = i + 1
            depth = 0
            while j < n:
                ch = src[j]
                if ch == "\\":
                    j += 2
                    continue
                if kotlin and ch == "$" and j + 1 < n and src[j + 1] == "{":
                    depth += 1
                    j += 2
                    continue
                if (kotlin and depth > 0) and ch == "}":
                    depth -= 1
                    j += 1
                    continue
                if interp and ch == "{":
                    if j + 1 < n and src[j + 1] == "{":
                        j += 2
                        continue
                    depth += 1
                    j += 1
                    continue
                if interp and ch == "}" and depth > 0:
                    depth -= 1
                    j += 1
                    continue
                if ch == '"' and depth == 0:
                    break
                j += 1
            yield start, j + 1, src[i + 1:j], interp
            i = j + 1
            continue
        i += 1


def unescape(body):
    out, i = [], 0
    while i < len(body):
        c = body[i]
        if c == "\\" and i + 1 < len(body):
            nxt = body[i + 1]
            if nxt == "u":
                out.append(chr(int(body[i + 2:i + 6], 16)))
                i += 6
                continue
            out.append({"n": "\n", "t": "\t", '"': '"', "'": "'", "\\": "\\", "$": "$", "r": "\r", "0": "\0"}.get(nxt, nxt))
            i += 2
            continue
        out.append(c)
        i += 1
    return "".join(out)


def kotlin_template(body):
    """'«$name» є ${a.b}' -> ('«{0}» є {1}', ['name', 'a.b'])"""
    key, args, i = [], [], 0
    while i < len(body):
        c = body[i]
        if c == "\\":
            key.append(body[i:i + 2])
            i += 2
            continue
        if c == "$" and i + 1 < len(body) and body[i + 1] == "{":
            depth, j = 1, i + 2
            while depth:
                if body[j] == "{":
                    depth += 1
                elif body[j] == "}":
                    depth -= 1
                j += 1
            args.append(body[i + 2:j - 1])
            key.append("{%d}" % (len(args) - 1))
            i = j
            continue
        if c == "$" and i + 1 < len(body) and (body[i + 1].isalpha() or body[i + 1] == "_"):
            j = i + 1
            while j < len(body) and (body[j].isalnum() or body[j] == "_"):
                j += 1
            args.append(body[i + 1:j])
            key.append("{%d}" % (len(args) - 1))
            i = j
            continue
        key.append(c)
        i += 1
    return "".join(key), args


def cs_template(body):
    """C# interpolation '{x}' / '{x:0.0}' -> '{0}' / '{0:0.0}'"""
    key, args, i = [], [], 0
    while i < len(body):
        c = body[i]
        if c == "\\":
            key.append(body[i:i + 2])
            i += 2
            continue
        if c == "{" and body[i:i + 2] == "{{":
            key.append("{{")
            i += 2
            continue
        if c == "}" and body[i:i + 2] == "}}":
            key.append("}}")
            i += 2
            continue
        if c == "{":
            depth, j = 1, i + 1
            while depth:
                if body[j] in "({[":
                    depth += 1 if body[j] == "{" else 0
                if body[j] == "}":
                    depth -= 1
                    if depth == 0:
                        break
                j += 1
            inner = body[i + 1:j]
            # split a format part "expr:fmt" (not inside parentheses or quotes)
            fmt, depth2, q = "", 0, False
            for k, ch in enumerate(inner):
                if ch == '"':
                    q = not q
                elif not q and ch in "([":
                    depth2 += 1
                elif not q and ch in ")]":
                    depth2 -= 1
                elif not q and depth2 == 0 and ch == ":" and inner[k - 1] != ":" and (k + 1 >= len(inner) or inner[k + 1] != ":"):
                    if "?" not in inner[:k]:
                        fmt = inner[k:]
                        inner = inner[:k]
                        break
            args.append(inner)
            key.append("{%d%s}" % (len(args) - 1, fmt))
            i = j + 1
            continue
        key.append(c)
        i += 1
    return "".join(key), args


# ---------------------------------------------------------------- keys in the code

CALL_KT = re.compile(r'\btr\(\s*"((?:[^"\\]|\\.)*)"')
CALL_CS = re.compile(r'\bTr\.[TL]\(\s*"((?:[^"\\]|\\.)*)"')
LOC_XAML = re.compile(r"\{local:Loc '((?:[^'\\]|\\.)*)'\}")


def xaml_unescape(s):
    s = re.sub(r"\\(.)", r"\1", s)
    return s.replace("&quot;", '"').replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&#x0a;", "\n").replace("&#10;", "\n")


def strip_comments(src):
    """Drops // and /* */ comments (examples in doc comments are not texts of the app)."""
    out, last = [], 0
    for a, b, body, _ in literals(src, True):
        out.append(re.sub(r"/\*.*?\*/|//[^\n]*", "", src[last:a], flags=re.S))
        out.append(src[a:b])
        last = b
    out.append(re.sub(r"/\*.*?\*/|//[^\n]*", "", src[last:], flags=re.S))
    return "".join(out)


def code_keys():
    keys = {}
    for f in kotlin_files():
        s = strip_comments(open(f, encoding="utf-8").read())
        for m in CALL_KT.finditer(s):
            keys.setdefault(unescape(m.group(1)), set()).add(os.path.basename(f))
        # keys declared for later translation: K("...") marks them (enums, lists built once)
        for m in re.finditer(r'\bK\(\s*"((?:[^"\\]|\\.)*)"', s):
            keys.setdefault(unescape(m.group(1)), set()).add(os.path.basename(f))
    for f in cs_files():
        s = strip_comments(open(f, encoding="utf-8").read())
        for m in CALL_CS.finditer(s):
            keys.setdefault(unescape(m.group(1)), set()).add(os.path.basename(f))
        for m in re.finditer(r'\bTr\.K\(\s*"((?:[^"\\]|\\.)*)"', s):
            keys.setdefault(unescape(m.group(1)), set()).add(os.path.basename(f))
    for f in xaml_files():
        s = open(f, encoding="utf-8").read()
        for m in LOC_XAML.finditer(s):
            keys.setdefault(xaml_unescape(m.group(1)), set()).add(os.path.basename(f))
    return keys


def leftovers():
    """Ukrainian strings in the code that are not translated."""
    out = []
    for f in kotlin_files():
        s = open(f, encoding="utf-8").read()
        keep = KEEP_KT.get(os.path.basename(f), set()) | KEEP_ALL
        for a, b, body, _ in literals(s, True):
            if CYR.search(body) and not re.search(r'\b(?:tr|K)\(\s*$', s[max(0, a - 12):a]) and unescape(body) not in keep:
                out.append(f"{os.path.relpath(f, ROOT)}:{s.count(chr(10), 0, a) + 1}: {body[:60]}")
    for f in cs_files():
        s = open(f, encoding="utf-8").read()
        keep_cs = KEEP_CS.get(os.path.basename(f), set()) | KEEP_ALL
        for a, b, body, _ in literals(s, False):
            if CYR.search(body) and not re.search(r'\bTr\.[TKL]\(\s*$', s[max(0, a - 12):a]) and unescape(body) not in keep_cs:
                out.append(f"{os.path.relpath(f, ROOT)}:{s.count(chr(10), 0, a) + 1}: {body[:60]}")
    for f in xaml_files():
        s = open(f, encoding="utf-8").read()
        for m in re.finditer(r'(\w+)="([^"{][^"]*)"', s):
            if CYR.search(m.group(2)) and m.group(2) not in KEEP_ALL:
                out.append(f"{os.path.relpath(f, ROOT)}:{s.count(chr(10), 0, m.start()) + 1}: {m.group(1)}={m.group(2)[:50]}")
    return out


def check():
    table = json.load(open(TABLE, encoding="utf-8"))
    keys = code_keys()
    bad = 0
    for k in sorted(keys):
        t = table.get(k)
        missing = [l for l in LANGS if not t or not str(t.get(l, "")).strip()]
        if missing:
            print(f"untranslated ({', '.join(missing)}): {k!r}  [{', '.join(sorted(keys[k]))}]")
            bad += 1
            continue
        holes = set(re.findall(r"\{\d+[^}]*\}", k))
        for l in LANGS:
            if set(re.findall(r"\{\d+[^}]*\}", t[l])) != holes:
                print(f"placeholders differ in {l}: {k!r} -> {t[l]!r}")
                bad += 1
    for line in leftovers():
        print("not wrapped:", line)
        bad += 1
    unused = sorted(set(table) - set(keys))
    for k in unused:
        print(f"note: unused translation {k!r}")
    print(f"{len(keys)} texts, {bad} problems")
    return 1 if bad else 0


# ---------------------------------------------------------------- wrapping (one-off)

def wrap_kotlin(path, skip_lines=()):
    s = open(path, encoding="utf-8").read()
    keep = KEEP_KT.get(os.path.basename(path), set())
    out, last = [], 0
    for a, b, body, _ in literals(s, True):
        if not CYR.search(body) or unescape(body) in keep:
            continue
        line = s.count("\n", 0, a) + 1
        if line in skip_lines or re.search(r'\b(?:tr|K)\(\s*$', s[max(0, a - 12):a]):
            continue
        key, args = kotlin_template(body)
        call = 'tr("%s"%s)' % (key, "".join(", " + x for x in args))
        out.append(s[last:a])
        out.append(call)
        last = b
    out.append(s[last:])
    new = "".join(out)
    if new != s:
        open(path, "w", encoding="utf-8").write(new)
    return new != s


def wrap_cs(path):
    s = open(path, encoding="utf-8").read()
    out, last = [], 0
    for a, b, body, interp in literals(s, False):
        if not CYR.search(body):
            continue
        if re.search(r'\bTr\.[TK]\(\s*$', s[max(0, a - 12):a]):
            continue
        if interp:
            key, args = cs_template(body)
        else:
            key, args = body, []
        call = 'Tr.T("%s"%s)' % (key, "".join(", " + x for x in args))
        out.append(s[last:a])
        out.append(call)
        last = b
    out.append(s[last:])
    new = "".join(out)
    if new != s:
        open(path, "w", encoding="utf-8").write(new)
    return new != s


def wrap_xaml(path):
    s = open(path, encoding="utf-8").read()

    def rep(m):
        attr, val = m.group(1), m.group(2)
        if not CYR.search(val) or val.startswith("{"):
            return m.group(0)
        esc = val.replace("\\", "\\\\").replace("'", "\\'").replace(",", "\\,").replace("=", "\\=")
        return f"{attr}=\"{{local:Loc '{esc}'}}\""
    new = re.sub(r'\b(Text|Content|ToolTip|Header|Title|Value|Tag|Caption|AutomationProperties\.Name)="([^"]*)"', rep, s)
    if new != s:
        open(path, "w", encoding="utf-8").write(new)
    return new != s


if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else "check"
    if cmd == "check":
        sys.exit(check())
    if cmd == "keys":
        for k, files in sorted(code_keys().items()):
            print(json.dumps(k, ensure_ascii=False), "  #", ", ".join(sorted(files)))
    if cmd == "leftovers":
        print("\n".join(leftovers()))
    if cmd == "wrap":
        for f in kotlin_files():
            if wrap_kotlin(f):
                print("wrapped", os.path.relpath(f, ROOT))
        for f in cs_files():
            if os.path.basename(f) not in ("Translator.cs",) and wrap_cs(f):
                print("wrapped", os.path.relpath(f, ROOT))
        for f in xaml_files():
            if wrap_xaml(f):
                print("wrapped", os.path.relpath(f, ROOT))
