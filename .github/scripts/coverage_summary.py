"""Print a markdown per-module JaCoCo line-coverage table vs the CONSTRAINTS.md bars."""
import glob
import xml.etree.ElementTree as ET

BARS = {"core": 90, "partner-lock": 90, "blocking": 50, "app": 50}

print("<!-- anchor-coverage -->\n### JaCoCo line coverage\n")
print("| Module | Lines | Coverage | Bar | |\n|---|---|---|---|---|")
for module, bar in BARS.items():
    files = glob.glob(f"{module}/build/reports/jacoco/**/*.xml", recursive=True)
    if not files:
        print(f"| {module} | n/a | n/a | {bar}% | no report |")
        continue
    lines = [c for c in ET.parse(files[0]).getroot().findall("counter") if c.get("type") == "LINE"]
    cov = int(lines[0].get("covered")) if lines else 0
    total = cov + (int(lines[0].get("missed")) if lines else 0)
    pct = 100 * cov / total if total else 0
    print(f"| {module} | {cov}/{total} | {pct:.1f}% | {bar}% | {'no lines' if not total else 'ok' if pct >= bar else 'below bar'} |")
