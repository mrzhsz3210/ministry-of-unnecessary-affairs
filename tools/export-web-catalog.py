"""Copy the Android game's literal case and incident tables to the static website.

Run with Python 3 after editing Catalog.kt or the incident list in Game.kt.
Only constructor calls with strings and integer literals are accepted.
"""
import ast
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "app/src/main/java/com/nolan/ministry/domain"
METRICS = ("funds", "satisfaction", "reputation", "efficiency")
FIELDS = {
    "CaseTemplate": ("key", "title", "applicant", "category", "request", "evidence",
                     "supplement", "approval", "rejection"),
    "Incident": ("title", "body", "change"),
    "Delta": METRICS,
}


def read_value(node):
    if not isinstance(node, ast.Call):
        value = ast.literal_eval(node)
        if type(value) not in (str, int):
            raise ValueError(f"Expected literal text or integer: {ast.dump(node)}")
        return value
    if not isinstance(node.func, ast.Name) or node.func.id not in FIELDS:
        raise ValueError(f"Unknown constructor: {ast.dump(node.func)}")
    names = FIELDS[node.func.id]
    result = dict(zip(names, map(read_value, node.args)))
    if len(node.args) > len(names):
        raise ValueError("Too many positional arguments")
    for keyword in node.keywords:
        if keyword.arg not in names or keyword.arg in result:
            raise ValueError(f"Unknown or duplicate field {keyword.arg}")
        result[keyword.arg] = read_value(keyword.value)
    if node.func.id == "Delta":
        return {key: result.get(key, 0) for key in names}
    if set(result) != set(names):
        raise ValueError(f"Missing fields in {node.func.id}")
    return result


def read_table(file, declaration, element):
    lines = (DOMAIN / file).read_text(encoding="utf-8").splitlines()
    start = next(i for i, line in enumerate(lines) if line.strip() == declaration)
    indentation = lines[start][:len(lines[start]) - len(lines[start].lstrip())]
    end = lines.index(indentation + ")", start + 1)
    literal = "[\n" + "\n".join(lines[start+1:end]) + "\n]"
    nodes = ast.parse(literal, mode="eval").body.elts
    if not all(isinstance(node, ast.Call) and isinstance(node.func, ast.Name)
               and node.func.id == element for node in nodes):
        raise ValueError(f"Unexpected entries in {declaration}")
    return [read_value(node) for node in nodes]


def emit(name, rows):
    # Keep individual records on their own lines to ease reviewing data changes.
    records = (json.dumps(row, ensure_ascii=False, separators=(", ", ": ")) for row in rows)
    return f"export const {name} = [\n  " + ",\n  ".join(records) + "\n];\n"


cases = read_table("Catalog.kt", "val all = listOf(", "CaseTemplate")
incidents = read_table("Game.kt", "private val incidents = listOf(", "Incident")
if len({row["key"] for row in cases}) != len(cases) or len(cases) < 5 or not incidents:
    raise ValueError("Invalid case or incident tables")
output = "// Generated from the Android game by tools/export-web-catalog.py.\n"
output += emit("catalog", cases) + "\n" + emit("incidents", incidents)
(ROOT / "docs/catalog.js").write_text(output, encoding="utf-8", newline="\n")
