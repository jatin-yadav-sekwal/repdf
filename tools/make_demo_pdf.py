"""Builds dist/RePDF-ContentsDemo.pdf: a small document with a real nested outline,
so the contents (ToC) button can be tried on a device that has no chapter-split PDF handy.
"""

import os

import pymupdf

CHAPTERS = [
    ("1  Introduction", 1, [
        ("1.1  What this is", 2),
        ("1.2  Before you start", 3),
    ]),
    ("2  Setting Up", 5, [
        ("2.1  Requirements", 6),
        ("2.2  Installation", 7),
        ("2.2.1  Typical install", 8),
        ("2.2.2  Troubleshooting", 9),
    ]),
    ("3  Everyday Use", 11, [
        ("3.1  Opening a document", 12),
        ("3.2  Scrolling and zoom", 13),
        ("3.3  Sharing", 14),
    ]),
    ("4  Reference", 16, [
        ("4.1  Keyboard and gestures", 17),
        ("4.2  Supported files", 18),
        ("4.3  Limits", 19),
    ]),
    ("Appendix A  Glossary", 21, []),
    ("Appendix B  Notes", 23, []),
]

BODY = (
    "This is sample text so the pages have something on them while you try the "
    "contents panel. Tap the chapter icon in the title bar to jump to any section. "
    "The list keeps its nesting, so subsections open in place. "
)


def build() -> None:
    total = 24
    doc = pymupdf.open()
    for i in range(total):
        page = doc.new_page(width=595, height=842)
        page.insert_text((64, 90), f"Page {i + 1}", fontsize=9, color=(0.55, 0.55, 0.55))
        for row in range(10):
            page.insert_text(
                (64, 130 + row * 26), BODY[(row * 40) % 120:(row * 40) % 120 + 78], fontsize=10
            )

    toc = []
    for title, page, children in CHAPTERS:
        toc.append([1, title, page])
        for child_title, child_page in children:
            level = 3 if child_title.startswith(("2.2.1", "2.2.2")) else 2
            toc.append([level, child_title, child_page])
    doc.set_toc(toc)

    out = os.path.join("dist", "RePDF-ContentsDemo.pdf")
    os.makedirs("dist", exist_ok=True)
    doc.save(out, garbage=3, deflate=True)
    doc.close()

    check = pymupdf.open(out)
    print(f"{out}: {os.path.getsize(out)}B, {check.page_count} pages, {len(check.get_toc())} entries")
    for level, title, page in check.get_toc():
        print(f"  {'  ' * (level - 1)}{title} -> p{page}")
    check.close()


if __name__ == "__main__":
    build()
