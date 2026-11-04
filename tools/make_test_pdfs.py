"""Generates the PDF fixtures used by PdfOutlineReaderTest.

Two kinds of file:
  * PyMuPDF-made documents, which exercise the ordinary cross-reference table path.
  * One hand-built file whose catalog and outline live inside a compressed object stream
    with a cross-reference stream using the PNG "Up" predictor, which is what modern
    producers (Chrome, LibreOffice, Acrobat) actually write.
"""

import json
import os
import zlib

import pymupdf

OUT = os.path.join("app", "src", "test", "resources", "pdf")
os.makedirs(OUT, exist_ok=True)


def new_doc(pages: int) -> pymupdf.Document:
    doc = pymupdf.open()
    for i in range(pages):
        page = doc.new_page(width=595, height=842)
        page.insert_text((72, 90), f"Page {i + 1}", fontsize=24)
        page.insert_text((72, 130), "Fixture content. " * 8, fontsize=11)
    return doc


def make(name: str, toc, pages: int = 12):
    doc = new_doc(pages)
    if toc:
        doc.set_toc(toc)
    path = os.path.join(OUT, name)
    doc.save(path, garbage=3, deflate=True)
    doc.close()
    check = pymupdf.open(path)
    print(f"{name}: {os.path.getsize(path)}B toc={check.get_toc(simple=False)[:2]}")
    check.close()


# PyMuPDF TOC format: [level, title, page(1-based), dest]
make("toc-flat.pdf", [
    [1, "Introduction", 1],
    [1, "Getting Started", 2],
    [1, "Configuration", 5],
    [1, "Appendix A: Flags", 11],
])

make("toc-nested.pdf", [
    [1, "1 Introduction", 1],
    [2, "1.1 Scope", 2],
    [2, "1.2 Conventions", 3],
    [1, "2 Data", 4],
    [2, "2.1 Sources", 5],
    [3, "2.1.1 Files", 6],
    [3, "2.1.2 Streams", 7],
    [1, "3 Classification", 8],
    [1, "4 What You Get", 12],
])

make("toc-none.pdf", None, pages=3)

make("toc-unicode.pdf", [
    [1, "Préface", 1],
    [1, "Überblick — Grundlagen", 2],
    [1, "日本語の章", 3],
], pages=4)


# ---------------------------------------------------------------- xref stream + objstm

def build_xref_stream_pdf() -> bytes:
    """A minimal PDF 1.5 file: catalog + outline objects in an object stream, xref stream."""
    out = bytearray()

    def emit(chunk: bytes) -> int:
        offset = len(out)
        out.extend(chunk)
        return offset

    off = {}
    off[1] = emit(b"1 0 obj\n<< /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >>\nendobj\n")
    off[2] = emit(b"2 0 obj\n<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>\nendobj\n")
    off[3] = emit(b"3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] >>\nendobj\n")
    off[4] = emit(b"4 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] >>\nendobj\n")

    # Objects 5, 6, 7 live inside object stream 8.
    bodies = [
        b"<< /Type /Outlines /First 6 0 R /Last 7 0 R /Count 2 >>",
        b"<< /Title (Chapter One) /Parent 5 0 R /Next 7 0 R /Dest [3 0 R /Fit] >>",
        b"<< /Title (Chapter Two) /Parent 5 0 R /Dest [4 0 R /Fit] >>",
    ]
    header = b""
    position = 0
    for number, body in zip((5, 6, 7), bodies):
        header += b"%d %d " % (number, position)
        position += len(body) + 1
    payload = header + b"\n".join(bodies)
    compressed = zlib.compress(payload, 9)

    off[8] = emit(
        b"8 0 obj\n<< /Type /ObjStm /N 3 /First " + str(len(header)).encode()
        + b" /Filter /FlateDecode /Length " + str(len(compressed)).encode() + b" >>\nstream\n"
        + compressed + b"\nendstream\nendobj\n"
    )

    # Cross-reference stream, object 9, with 5-byte rows: type(1) + offset(2) + index(2).
    width = 5
    rows = []

    def row(kind: int, field1: int, field2: int) -> bytes:
        return bytes([kind]) + field1.to_bytes(2, "big") + field2.to_bytes(2, "big")

    rows.append(row(0, 0, 0xFFFF))          # 0: free list head
    for number in (1, 2, 3, 4):
        rows.append(row(1, off[number], 0))
    for index, number in enumerate((5, 6, 7)):
        rows.append(row(2, 8, index))
    rows.append(row(1, off[8], 0))
    xref_offset = len(out)
    rows.append(row(1, xref_offset, 0))      # 9: the xref stream itself

    # PNG "Up" predictor (12): every row is stored as a delta against the previous one.
    previous = bytes(width)
    encoded = bytearray()
    for current in rows:
        encoded.append(2)
        encoded.extend((current[i] - previous[i]) & 0xFF for i in range(width))
        previous = current
    stream = zlib.compress(bytes(encoded), 9)

    emit(
        b"9 0 obj\n<< /Type /XRef /Size 10 /W [1 2 2] /Root 1 0 R "
        b"/Filter /FlateDecode /DecodeParms << /Predictor 12 /Columns 5 >> "
        b"/Length " + str(len(stream)).encode() + b" >>\nstream\n" + stream
        + b"\nendstream\nendobj\n"
    )

    out.extend(b"startxref\n" + str(xref_offset).encode() + b"\n%%EOF\n")
    return bytes(out)


path = os.path.join(OUT, "toc-xrefstream.pdf")
with open(path, "wb") as handle:
    handle.write(build_xref_stream_pdf())
doc = pymupdf.open(path)
print(f"toc-xrefstream.pdf: {os.path.getsize(path)}B toc={doc.get_toc()}")
doc.close()

print("\nExpected structure:")
print(json.dumps({
    "toc-flat.pdf": ["Introduction", "Getting Started", "Configuration", "Appendix A: Flags"],
    "toc-nested.pdf": ["1 Introduction", "1.1 Scope", "1.2 Conventions", "2 Data"],
    "toc-xrefstream.pdf": ["Chapter One", "Chapter Two"],
}, indent=2))
