#!/usr/bin/env python3
"""Line coverage of each Kotlin source file from Kover's XML report, lowest first.

Usage: kover-files.py REPORT.xml
Prints "percent covered/total path" per file, so a weak spot shows in the CI
log and the job summary, not only in the downloadable HTML report.
"""
import sys
import xml.etree.ElementTree as ET


def files(report):
    root = ET.parse(report).getroot()
    out = []
    for package in root.iter("package"):
        name = package.get("name", "").replace(".", "/")
        for source in package.iter("sourcefile"):
            for counter in source.findall("counter"):
                if counter.get("type") != "LINE":
                    continue
                missed, covered = int(counter.get("missed")), int(counter.get("covered"))
                total = missed + covered
                if total:
                    out.append((100.0 * covered / total, covered, total, f"{name}/{source.get('name')}"))
    return sorted(out)


def main(argv):
    if len(argv) != 2:
        print(__doc__.strip(), file=sys.stderr)
        return 2
    for pct, covered, total, path in files(argv[1]):
        print(f"{pct:5.1f}%  {covered:4d}/{total:<4d}  {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
