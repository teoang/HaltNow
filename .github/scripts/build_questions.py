#!/usr/bin/env python3
"""Copies the FAQ of the README to the website.

    python3 .github/scripts/build_questions.py README.md _site

The README is the only place where questions are written. Each `### Topic` of its `## FAQ` goes
where a page has `<!-- questions: Topic -->`, the same questions go in the page's data for search
engines (`<!-- questions data -->`), and all of them in index.md (`<!-- questions -->`).
A question is a <details> with its <summary> in bold and a <br> under it. The ones about permissions
have a `HaltNow asks you ….` line: the pages show the end of it under the title.
Anything the website can't show stops the build.
"""
import html
import json
import re
import sys
from pathlib import Path

REPO_FILES = "https://github.com/teoang/HaltNow/blob/main/"
PERMISSIONS = "Permissions"
ARROW = ('<svg aria-hidden="true" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" '
         'stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" style="display:block;flex:none">'
         '<path d="M6 9l6 6 6-6"/></svg>')
QUESTION = re.compile(r"<details>\n<summary><b>([^<\n]+)</b></summary>\n<br>\n\n"
                      r"(.+?)\n\n</details>", re.S)
WHEN = re.compile(r"HaltNow asks you (.+)\.")
TOPIC_MARK = re.compile(r"<!-- questions: (.+?) -->")
DATA_MARK, ALL_MARK = "<!-- questions data -->", "<!-- questions -->"
LINK = re.compile(r"\[([^\]]+)\]\(([^)]+)\)")
BROWSER_CELL = re.compile(
    r'<td><img src="site/(img/browsers/[^"]+)" width="\d+" height="\d+" align="absmiddle" alt=""> '
    r"<b>([^<]+)</b>(?:<br><sub>([^<]+)</sub>)?</td>"
)
BROWSER_TABLE = re.compile(r"^<table>\n(?:<tr>\n(?:" + BROWSER_CELL.pattern + r"\n)+</tr>\n)+</table>$")


def parse_browsers(block):
    """Parse a README browser icon table into [(icon_path, name, note_or_none), ...], or None."""
    if not BROWSER_TABLE.fullmatch(block):
        return None
    return [(m[1], m[2], m[3]) for m in BROWSER_CELL.finditer(block)]


def browsers_markdown(entries):
    return "\n".join(f"- {name} ({note})" if note else f"- {name}" for _, name, note in entries)


def read_faq(readme):
    """{topic: (intro, [(question, [block, …]), …])}, in the README's order."""
    found = re.search(r"^## FAQ\n(.*?)(?=^## |\Z)", readme, re.S | re.M)
    if not found:
        sys.exit("The README has no FAQ section")
    text = re.sub(r"(?<=\w)'(?=\w)", "’", found.group(1))
    text = LINK.sub(lambda m: m[0] if ":" in m[2] else f"[{m[1]}]({REPO_FILES}{m[2]})", text)
    before, *parts = re.split(r"^### (.+)\n", text, flags=re.M)
    if before.strip():
        sys.exit(f"FAQ: text before the first topic: {before.strip()[:80]}")
    topics = {}
    for topic, body in zip(parts[::2], parts[1::2]):
        questions = [(q, re.split(r"\n\n+", answer)) for q, answer in QUESTION.findall(body)]
        intro = QUESTION.sub("", body).strip()
        if not questions or "<" in intro or any("<" in block and not parse_browsers(block) for _, blocks in questions for block in blocks):
            sys.exit(f"FAQ: can't read the questions of {topic}. Is a blank line, a <b>, a <br> or a </details> missing?")
        topics[topic] = (intro, questions)
    return topics


def inline(text):
    text = html.escape(text, quote=False)
    text = LINK.sub(r'<a href="\2">\1</a>', text)
    # Names from the app: code in the README, bold on the website.
    return re.sub(r"`([^`]+)`", r"<b>\1</b>", text)


def plain(text):
    return re.sub("`", "", LINK.sub(r"\1", text))


def quote(block):
    return [p for p in re.sub(r"^> ?", "", block, flags=re.M).split("\n\n")]


def browser_cards(entries, unsupported=False):
    """Render a supported- or unsupported-browsers table as icon + name cards."""
    items = []
    for icon, name, note in entries:
        sub = f"<small>{html.escape(note, quote=False)}</small>" if note else ""
        items.append(
            f'<li><img src="{html.escape(icon, quote=False)}" width="28" height="28" alt="" loading="lazy">'
            f"<span><b>{html.escape(name, quote=False)}</b>{sub}</span></li>"
        )
    cls = "browsers no" if unsupported else "browsers"
    return f'<ul class="{cls}">' + "".join(items) + "</ul>"


def block_html(block, prev=""):
    browsers = parse_browsers(block)
    if browsers:
        return browser_cards(browsers, unsupported="cannot support" in prev.lower())
    if block.startswith("> "):
        # The message for a coding agent: try.js copies it.
        return ('<blockquote id="prompt">' + "".join(f"<p>{inline(p)}</p>" for p in quote(block)) +
                '</blockquote><p><button type="button" id="copy">Copy the message</button></p>')
    if block.startswith("- "):
        return "<ul>" + "".join(f"<li>{inline(line[2:])}</li>" for line in block.split("\n")) + "</ul>"
    if re.match(r"\d+\. ", block):
        return "<p>" + "<br>".join(inline(re.sub(r"^(\d+)\. ", r"\1) ", line)) for line in block.split("\n")) + "</p>"
    cls = " class=without" if block.startswith("Without it, ") else " class=tested" if block.startswith("Tested versions:") else ""
    return f"<p{cls}>{inline(block)}</p>"


def label(blocks):
    """When HaltNow asks for a permission, shown small under its name."""
    when = next((m[1] for m in map(WHEN.fullmatch, blocks) if m), None)
    return f"<small>{html.escape(plain(when[0].upper() + when[1:]), quote=False)}</small>" if when else ""


def anchor(question):
    """The question's own link: "Is it free?" -> faq.html#is-it-free."""
    return re.sub(r"[^a-z0-9]+", "-", re.sub("[\u2019']", "", question.lower())).strip("-")


def topic_html(intro, questions):
    def render_blocks(blocks):
        shown = [b for b in blocks if not WHEN.fullmatch(b)]
        return "".join(block_html(b, shown[i - 1] if i else "") for i, b in enumerate(shown))

    items = (f"<details id={anchor(q)}><summary><span>{html.escape(q, quote=False)}{label(blocks)}</span>"
             f"{ARROW}</summary>{render_blocks(blocks)}</details>" for q, blocks in questions)
    return (f"<p>{inline(intro)}</p>" if intro else "") + "".join(items)


def block_text(block):
    browsers = parse_browsers(block)
    if browsers:
        return browsers_markdown(browsers)
    return "\n\n".join(quote(block)) if block.startswith("> ") else block


def data(topics):
    entries = []
    for topic, (_, questions) in topics:
        for question, blocks in questions:
            name = f"What is this permission for: {question}?" if topic == PERMISSIONS else question
            text = "\n\n".join(plain(block_text(b)) for b in blocks)
            entries.append({"@type": "Question", "name": name, "acceptedAnswer": {"@type": "Answer", "text": text}})
    page = {"@context": "https://schema.org", "@graph": [{"@type": "FAQPage", "mainEntity": entries}]}
    return json.dumps(page, ensure_ascii=False).replace("</", "<\\/")


def markdown(topics):
    out = []
    for topic, (intro, questions) in topics.items():
        out += [f"### {topic}"] + ([intro] if intro else [])
        for question, blocks in questions:
            out += [f"#### {question}"] + [browsers_markdown(b) if (b := parse_browsers(block)) else block for block in blocks]
    return re.sub(r"`([^`]+)`", r"**\1**", "\n\n".join(out))


def main():
    topics, site = read_faq(Path(sys.argv[1]).read_text(encoding="utf-8")), Path(sys.argv[2])
    missing = [
        icon
        for _, questions in topics.values()
        for _, blocks in questions
        for block in blocks
        for icon, _, _ in (parse_browsers(block) or ())
        if not (site / icon).is_file()
    ]
    if missing:
        sys.exit(f"Missing browser icons in {site}: {missing}")
    placed = []
    for page in sorted(site.glob("*.html")):
        text = page.read_text(encoding="utf-8")
        names = TOPIC_MARK.findall(text)
        if not names:
            continue
        unknown = [n for n in names if n not in topics]
        if unknown or text.count(DATA_MARK) != 1:
            sys.exit(f"{page}: topics not in the README's FAQ: {unknown}" if unknown else f"{page} needs one {DATA_MARK}")
        placed += names
        text = text.replace(DATA_MARK, data([(n, topics[n]) for n in names]))
        page.write_text(TOPIC_MARK.sub(lambda m: topic_html(*topics[m[1]]), text), encoding="utf-8")
        ids = re.findall(r"\bid=[\"']?([\w-]+)", page.read_text(encoding="utf-8"))
        if len(ids) != len(set(ids)):
            sys.exit(f"{page}: two questions with the same link: {sorted({i for i in ids if ids.count(i) > 1})}")
    if sorted(placed) != sorted(topics):
        sys.exit(f"The pages show {sorted(placed)}, the README's FAQ has {sorted(topics)}")
    index = site / "index.md"
    text = index.read_text(encoding="utf-8")
    if text.count(ALL_MARK) != 1:
        sys.exit(f"{index} needs exactly one {ALL_MARK}")
    index.write_text(text.replace(ALL_MARK, markdown(topics)), encoding="utf-8")
    print(f"{sum(len(q) for _, q in topics.values())} questions in {len(topics)} topics")


if __name__ == "__main__":
    main()
