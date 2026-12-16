"""Prints the paper and the executive summary to PDF with an installed Edge or Chrome. No network needed.

    python research/paper/build_pdf.py

Draw the figures first with `figures.py`. Fails if the executive summary is not exactly two pages.
"""

import os
import re
import shutil
import subprocess
import tempfile
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
DOCUMENTS = {"paper.html": "paper.pdf", "summary.html": "executive-summary.pdf"}
BROWSERS = (r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
            r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
            r"C:\Program Files\Google\Chrome\Application\chrome.exe")


def browser():
    for path in BROWSERS:
        if os.path.exists(path):
            return path
    found = shutil.which("chromium") or shutil.which("google-chrome")
    if not found:
        raise SystemExit("No Edge or Chrome found")
    return found


def pages(pdf):
    return len(re.findall(rb"/Type\s*/Page(?![a-zA-Z])", pdf.read_bytes()))


def build(source, target):
    # The browser may hand work to a background process and return early, and it cannot write past Windows'
    # 260 character path limit, so print into a short temporary folder and wait for the file to settle.
    # The same background process can still hold its profile when we finish, so cleaning up is best effort.
    # (TemporaryDirectory raises on such a locked file in Python 3.13 even when told to ignore errors.)
    work = tempfile.mkdtemp()
    try:
        output = Path(work) / "out.pdf"
        subprocess.run([browser(), "--headless=new", "--disable-gpu", f"--user-data-dir={Path(work) / 'profile'}",
                        "--no-pdf-header-footer", f"--print-to-pdf={output}", source.as_uri()],
                       capture_output=True, timeout=120)
        size = -1
        for _ in range(120):
            if output.exists() and output.stat().st_size == size and size > 0:
                break
            size = output.stat().st_size if output.exists() else -1
            time.sleep(0.5)
        else:
            raise SystemExit(f"{source.name}: no PDF was written")
        shutil.copyfile(output, target)
    finally:
        shutil.rmtree(work, ignore_errors=True)


def main():
    for source, name in DOCUMENTS.items():
        build(HERE / source, HERE / name)
        print(f"{name}: {pages(HERE / name)} pages")
    if pages(HERE / "executive-summary.pdf") != 2:
        raise SystemExit("The executive summary must be exactly two pages")


if __name__ == "__main__":
    main()
