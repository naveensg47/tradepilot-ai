#!/usr/bin/env python3
"""Builds reference.docx: the Word style sheet pandoc uses for the design documents.

Starts from pandoc's own default reference document and adjusts fonts, heading colours, the
table style (borders, shaded header row) and the page (A4, 0.8 inch margins). Run once after changing the styles below; the result
is committed, so build-docs.sh does not need Python.

Usage: python3 make_reference_docx.py  (writes reference.docx next to this script)
"""
import pathlib
import re
import shutil
import subprocess
import tempfile
import zipfile

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / "reference.docx"
BRAND = "1F4E79"  # dark blue used in diagrams

TABLE_STYLE = f"""<w:style w:type="table" w:default="1" w:styleId="Table">
    <w:name w:val="Table" /><w:basedOn w:val="TableNormal" /><w:qFormat />
    <w:pPr><w:spacing w:before="40" w:after="40" /></w:pPr>
    <w:rPr><w:sz w:val="19" /><w:szCs w:val="19" /></w:rPr>
    <w:tblPr>
      <w:tblInd w:w="0" w:type="dxa" />
      <w:tblBorders>
        <w:top w:val="single" w:sz="4" w:space="0" w:color="9DB7D5" />
        <w:left w:val="single" w:sz="4" w:space="0" w:color="9DB7D5" />
        <w:bottom w:val="single" w:sz="4" w:space="0" w:color="9DB7D5" />
        <w:right w:val="single" w:sz="4" w:space="0" w:color="9DB7D5" />
        <w:insideH w:val="single" w:sz="4" w:space="0" w:color="9DB7D5" />
        <w:insideV w:val="single" w:sz="4" w:space="0" w:color="9DB7D5" />
      </w:tblBorders>
      <w:tblCellMar>
        <w:top w:w="40" w:type="dxa" /><w:left w:w="90" w:type="dxa" />
        <w:bottom w:w="40" w:type="dxa" /><w:right w:w="90" w:type="dxa" />
      </w:tblCellMar>
    </w:tblPr>
    <w:tblStylePr w:type="firstRow">
      <w:rPr><w:b /><w:color w:val="FFFFFF" /></w:rPr>
      <w:tcPr><w:shd w:val="clear" w:color="auto" w:fill="{BRAND}" /></w:tcPr>
    </w:tblStylePr>
  </w:style>"""


def restyle(styles: str) -> str:
    """Returns styles.xml with TradePilot fonts, colours and table style applied."""
    # Body font: Calibri 11 pt.
    styles = re.sub(
        r"<w:rPrDefault>.*?</w:rPrDefault>",
        '<w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Calibri" '
        'w:cs="Calibri" /><w:sz w:val="22" /><w:szCs w:val="22" /><w:lang w:val="en-GB" />'
        "</w:rPr></w:rPrDefault>",
        styles,
        flags=re.S,
    )
    # Headings and title: brand colour instead of the theme accent.
    styles = re.sub(
        r'<w:color w:val="[0-9A-F]{6}" w:themeColor="accent1"( w:themeShade="B5")? />',
        f'<w:color w:val="{BRAND}" />',
        styles,
    )
    sizes = {"Title": 48, "Subtitle": 30, "Heading1": 32, "Heading2": 26, "Heading3": 22}
    spacing = {"Heading1": (360, 120), "Heading2": (240, 80), "Heading3": (200, 60)}
    for sid, size in sizes.items():
        block = re.search(rf'<w:style [^>]*w:styleId="{sid}".*?</w:style>', styles, re.S).group(0)
        new = re.sub(r'<w:sz w:val="\d+" />', f'<w:sz w:val="{size}" />', block)
        new = re.sub(r'<w:szCs w:val="\d+" />', f'<w:szCs w:val="{size}" />', new)
        if sid in spacing:
            before, after = spacing[sid]
            new = re.sub(
                r'<w:spacing [^/]*/>', f'<w:spacing w:before="{before}" w:after="{after}" />', new
            )
        styles = styles.replace(block, new)
    # Table style with borders and a shaded header row.
    styles = re.sub(
        r'<w:style w:type="table" w:default="1" w:styleId="Table">.*?</w:style>',
        TABLE_STYLE,
        styles,
        flags=re.S,
    )
    # Inline code slightly smaller than body text, so it does not dominate tables.
    styles = re.sub(
        r'(<w:style [^>]*w:styleId="VerbatimChar">.*?)<w:sz w:val="22" />',
        r'\1<w:sz w:val="19" />',
        styles,
        flags=re.S,
    )
    return styles


def page_setup(document: str) -> str:
    """Returns document.xml with an A4 page and 0.8 inch margins (pandoc copies this section)."""
    sect = (
        '<w:sectPr><w:pgSz w:w="11906" w:h="16838" />'
        '<w:pgMar w:top="1152" w:right="1152" w:bottom="1152" w:left="1152" '
        'w:header="708" w:footer="708" w:gutter="0" /></w:sectPr>'
    )
    document = re.sub(r"<w:sectPr.*?</w:sectPr>", "", document, flags=re.S)
    return document.replace("</w:body>", sect + "</w:body>")


def main() -> None:
    """Creates reference.docx from pandoc's default with the styles above."""
    with tempfile.TemporaryDirectory() as tmp:
        default = pathlib.Path(tmp) / "default.docx"
        with open(default, "wb") as f:
            subprocess.run(
                ["pandoc", "--print-default-data-file", "reference.docx"], stdout=f, check=True
            )
        with zipfile.ZipFile(default) as src, zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED) as dst:
            for item in src.infolist():
                if item.filename.endswith("/"):
                    continue
                data = src.read(item.filename)
                if item.filename == "word/styles.xml":
                    data = restyle(data.decode("utf-8")).encode("utf-8")
                elif item.filename == "word/document.xml":
                    data = page_setup(data.decode("utf-8")).encode("utf-8")
                dst.writestr(item, data)
    print(f"wrote {OUT}")


if __name__ == "__main__":
    main()
