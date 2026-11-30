---
name: reading-files
description: "Read a file the user attached or pointed to (PDF, Word, Excel/CSV, PowerPoint, images, archives, JSON, text, ebooks) the right way instead of running cat on a binary. Use when a message lists '[Attached file: …]' or '[Attached image: …]', mentions a file in ~/uploads or on the phone's storage, or asks about a file you haven't read yet."
license: Apache-2.0. Written for Saturn.
---

# Reading files on Saturn

Attachments are saved in `~/uploads`; the message ends with lines like `[Attached file: /path]`. Files on the
phone's shared storage are under `/storage/emulated/0` (Downloads: `/storage/emulated/0/Download`).

First look at what you have: `ls -la <path>` and `file <path>` (`apk add -q file` if missing). Then pick by type, and
read only as much as the question needs: page counts and a table of contents before whole documents.

| Type | How to read it |
|---|---|
| Text, Markdown, code, JSON, CSV under ~200 KB | the `read` tool (CSV: also `python3 -c "import pandas as pd; …"` for big ones) |
| Big JSON | `jq 'keys'`, `jq '.items | length'`, then the parts you need |
| PDF | `apk add -q poppler-utils`; `pdfinfo f.pdf` (pages), `pdftotext -layout -f 1 -l 5 f.pdf -` (text); scanned pages: render with `pdftoppm -png -r 80 -f 3 -l 3 f.pdf $TMPDIR/p` and read the PNG. Tables: the pdf skill (pdfplumber). |
| Word .docx | `pip install -q python-docx`; `python3 -c "import docx,sys; d=docx.Document(sys.argv[1]); print('\n'.join(p.text for p in d.paragraphs))" f.docx`; tables via `d.tables` |
| Excel .xlsx/.xls | `apk add -q py3-pandas py3-openpyxl`; list sheets first (`pd.ExcelFile(f).sheet_names`), then `pd.read_excel(f, sheet_name=…, nrows=50)` |
| PowerPoint .pptx | `pip install -q python-pptx`; loop over `Presentation(f).slides` and print each shape's text and the notes |
| Images (png, jpg, webp…) | the `read` tool shows them to you directly; for text in a photo just look at it (OCR only for long scans) |
| Archives (zip, tar, gz) | list first (`unzip -l`, `tar tf`), extract into `$TMPDIR`, then read what's relevant |
| Ebooks (epub) | it's a zip of HTML: `unzip -l`, then read the chapter files |
| Old .doc / .ppt / .xls | these need LibreOffice to convert (a big download, ~150 MB): tell the user before installing it |

Tips:
- Say which file and which part you read when you answer (e.g. "pages 2–4 of the contract").
- Large files: summarise structure first, then read the sections the question is about.
- Never print a whole binary file; if a tool fails, check `file` output and try the next approach.
