"""Checks the Python side of the app: every lesson runs, the primer designer works."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "engine", "python"))
sys.path.insert(0, os.path.join(HERE, "..", "app", "src", "main", "python"))

import echo_app  # noqa: E402
from echo.interpreter import run_source  # noqa: E402

failed = 0
for i, title in enumerate(echo_app.lesson_titles()):
    out = []
    ok, err = run_source(echo_app.lesson(i), output=out.append, input_fn=lambda p: 5)
    print("ok  " if ok else "FAIL", title, err or "")
    failed += not ok

text, code = echo_app.design(echo_app.gfp(), "100", "1000", "60")
out = []
ok, err = run_source(code, output=out.append)
print("ok  " if ok and "FORWARD" in text else "FAIL", "primer designer", err or "")
failed += not (ok and "FORWARD" in text)
msg, _ = echo_app.design("ACGT", 100, 1000, 60)
print("ok  " if "at least 60" in msg else "FAIL", "short template message")
failed += "at least 60" not in msg
print("examples:", ", ".join(echo_app.examples()))
sys.exit(1 if failed else 0)
