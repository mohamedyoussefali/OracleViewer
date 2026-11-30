"""Turn the Navicat dump of the Oracle schema into the app's offline snapshot.

Reads  : <project>/../S2026.sql   (ITEMS, ITEMS_SIZES, CUSTOMERS_VENDORS)
Writes : app/src/main/assets/items.tsv

Columns: code <TAB> barcode <TAB> name <TAB> supplier <TAB> price <TAB> qty

Run:  python tools/make_snapshot.py [path-to-sql]
"""

import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
APP = os.path.dirname(HERE)
ROOT = os.path.dirname(APP)
DEFAULT_SQL = os.path.join(ROOT, "S2026.sql")
OUT = os.path.join(APP, "app", "src", "main", "assets", "items.tsv")

TABLES = ("ITEMS", "ITEMS_SIZES", "CUSTOMERS_VENDORS")


def split_values(text):
    """Split the inside of a VALUES(...) tuple into raw tokens."""
    parts, buf = [], []
    depth = 0
    in_str = False
    i = 0
    while i < len(text):
        ch = text[i]
        if in_str:
            if ch == "'":
                if i + 1 < len(text) and text[i + 1] == "'":
                    buf.append("''")
                    i += 2
                    continue
                in_str = False
            buf.append(ch)
        elif ch == "'":
            in_str = True
            buf.append(ch)
        elif ch == "(":
            depth += 1
            buf.append(ch)
        elif ch == ")":
            depth -= 1
            buf.append(ch)
        elif ch == "," and depth == 0:
            parts.append("".join(buf).strip())
            buf = []
        else:
            buf.append(ch)
        i += 1
    parts.append("".join(buf).strip())
    return parts


def literal(token):
    """Best-effort conversion of one SQL literal to a Python string or None."""
    t = token.strip()
    upper = t.upper()
    if upper == "NULL":
        return None
    if t.startswith("'") and t.endswith("'") and len(t) >= 2:
        return t[1:-1].replace("''", "'")
    if upper.startswith("TO_DATE(") or upper.startswith("TO_TIMESTAMP("):
        inner = t[t.index("(") + 1: t.rindex(")")]
        first = split_values(inner)[0]
        return literal(first)
    return t


def read_rows(path):
    rows = {name: [] for name in TABLES}
    prefix = 'INSERT INTO "S2026"."'
    with open(path, "r", encoding="utf-8", errors="replace") as fh:
        for line in fh:
            if not line.startswith(prefix):
                continue
            rest = line[len(prefix):]
            quote = rest.find('"')
            table = rest[:quote]
            if table not in rows:
                continue
            if "VALUES" not in rest:
                continue
            body = rest[rest.index("VALUES") + len("VALUES"):].strip()
            if body.startswith("("):
                body = body[1:]
            end = body.rfind(")")
            if end >= 0:
                body = body[:end]
            rows[table].append([literal(tok) for tok in split_values(body)])
    return rows


def to_float(value):
    if value is None:
        return 0.0
    try:
        return float(str(value).replace(",", "."))
    except ValueError:
        return 0.0


def clean(value):
    if value is None:
        return ""
    return " ".join(str(value).split())


def main():
    sql = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_SQL
    if not os.path.exists(sql):
        raise SystemExit("SQL dump not found: %s" % sql)

    rows = read_rows(sql)

    suppliers = {}
    for row in rows["CUSTOMERS_VENDORS"]:
        if len(row) < 3:
            continue
        key = (str(row[0]), str(row[2]))
        suppliers[key] = clean(row[1])

    prices = {}
    for row in rows["ITEMS_SIZES"]:
        if len(row) < 7:
            continue
        code = str(row[0])
        price = to_float(row[6])          # IS_SALES1
        if code not in prices or price > prices[code]:
            prices[code] = price

    out = []
    for row in rows["ITEMS"]:
        if len(row) < 13:
            continue
        code = clean(row[0])
        name = clean(row[1])
        if not code or not name:
            continue
        supplier = suppliers.get((clean(row[6]), clean(row[7])), "")
        barcode = clean(row[12])
        out.append((code, barcode, name, supplier, prices.get(code, 0.0), to_float(row[10])))

    out.sort(key=lambda r: r[2])
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as fh:
        for code, barcode, name, supplier, price, qty in out:
            fh.write("\t".join((code, barcode, name, supplier,
                                "%.2f" % price, "%g" % qty)) + "\n")

    print("items: %d  suppliers: %d  -> %s" % (len(out), len(suppliers), OUT))
    for code, barcode, name, supplier, price, qty in out:
        print("  %-8s %-9s %-28s %-22s %8.2f %8g"
              % (code, barcode, name[:28], supplier[:22], price, qty))
    return 0


if __name__ == "__main__":
    sys.exit(main())
