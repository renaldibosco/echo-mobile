"""Bridge between the Android app (Java) and the Echo interpreter (Python)."""
import os
import traceback

import echo
from echo.interpreter import run_source

EXAMPLES_DIR = os.path.join(os.path.dirname(echo.__file__), "examples")
ORDER = ["hello", "bio", "types", "control", "gates", "cyber", "ml", "ai"]


def run(code, bridge, files_dir, provider, key, model):
    os.environ["ECHO_HOME"] = files_dir
    for name, value in (("ECHO_AI_PROVIDER", provider), ("ECHO_AI_KEY", key), ("ECHO_AI_MODEL", model)):
        if value:
            os.environ[name] = value
        else:
            os.environ.pop(name, None)
    try:
        os.chdir(files_dir)
        ok, err = run_source(code, output=lambda s: bridge.say(s), input_fn=lambda p: bridge.ask(p),
                             should_stop=lambda: bridge.stopRequested(),
                             filename=os.path.join(files_dir, "main.echo"))
        if not ok:
            bridge.error(err)
    except Exception:
        bridge.error("Internal error:\n" + traceback.format_exc(limit=3))
    finally:
        bridge.done()


def to_java(code, class_name):
    from echo.transpile.java import to_java as conv
    try:
        return conv(code, class_name or "Program")
    except echo.EchoError as e:
        return "// Could not convert:\n// " + str(e).replace("\n", "\n// ")


def to_python(code):
    from echo.transpile.python import to_python as conv
    try:
        return conv(code)
    except echo.EchoError as e:
        return "# Could not convert:\n# " + str(e).replace("\n", "\n# ")


def java_runtime():
    path = os.path.join(os.path.dirname(echo.__file__), "java", "echo", "EchoRuntime.java")
    with open(path, encoding="utf-8") as f:
        return f.read()


def examples():
    names = [f[:-5] for f in os.listdir(EXAMPLES_DIR) if f.endswith(".echo")]
    return sorted(names, key=lambda n: (ORDER.index(n) if n in ORDER else 99, n))


def example(name):
    with open(os.path.join(EXAMPLES_DIR, name + ".echo"), encoding="utf-8") as f:
        return f.read()


def check(code):
    """'' if there are no problems, else one line per error or warning."""
    from echo.checker import check_source
    return "\n".join(d.format() for d in check_source(code))


def needs_upgrade(code):
    from echo.checker import check_source
    return any(d.code == "E104" for d in check_source(code))


def upgrade(code):
    from echo.upgrade import upgrade_source
    try:
        return upgrade_source(code)[0]
    except echo.EchoError:
        return code


def format(code):  # noqa: A001  (called from Java)
    from echo.formatter import format_source
    try:
        return format_source(code)
    except echo.EchoError as e:
        return str(e)


def reference():
    from echo.modules import GLOBALS, MODULES, build
    from echo.values import Builtin
    build()
    lines = [SYNTAX.strip(), "", "== GLOBAL FUNCTIONS =="]
    for name in sorted(GLOBALS):
        v = GLOBALS[name]
        lines.append("  " + (v.doc if isinstance(v, Builtin) and v.doc else name))
    lines.append("")
    for mname in sorted(MODULES):
        mod = MODULES[mname]
        lines.append("== %s: %s ==" % (mname.upper(), mod.doc))
        for name in sorted(mod.members):
            v = mod.members[name]
            lines.append("  " + (v.doc if isinstance(v, Builtin) and v.doc else "%s.%s" % (mname, name)))
        lines.append("")
    return "\n".join(lines)


SYNTAX = """
ECHO 2 QUICK GUIDE
One statement per line. Blocks end with `end`. Comments start with #. Text uses "double quotes".

set x to 5                         set x to x + 1
set gc_target: number to 50        (types are optional: number integer text boolean list map dna rna protein)
say "GC is {bio.gc(seq)}%"         (put code inside {} in text)
ask "Your name?" into name

if x > 3 then ... else if x > 1 then ... else ... end    (conditions must be true or false)
repeat 3 times ... end             while x < 10 ... end
for each item in items ... end     for each key, value in map ... end
for i from 1 to 10 step 2 ... end  break   continue

define area(w: number, h: number = 1) -> number ... return w * h end
set double to fn(x) -> x * 2
try ... catch problem ... say problem.code, problem.message ... end     fail "message"
record Gene(name: text, seq: dna = "")        Gene("gfp", "ATG")
use "helpers.echo"                 then call helpers.function(...)

Values: 12  3.5  "text"  true  false  nothing
Lists: [1, 2, 3]  (positions start at 0)  items[0]  items[1:3]   add item to items
Maps:  {name: "gfp", length: 720}   m.name   m["name"]
Maths: + - * / // % ^      Compare: == != < > <= >= in, not in
Logic gates: and or not xor nand nor xnor   (true/false give true/false, 1/0 give 1/0)
Modules: bio math random file json time gates cyber stats ml ai  ->  bio.gc(seq), math.sqrt(2), ai.ask("...")
Errors have codes like E201. Check finds mistakes before you run. Format tidies the layout.
"""


# ---------------------------------------------------------------- Echo Mobile: primer designer
GFP = ("ATGGCTAGCAAAGGAGAAGAACTTTTCACTGGAGTTGTCCCAATTCTTGTTGAATTAGATGGTGATGTTAATGGGCACAAATTTTCTGTCAGTGGAGAGGGTGAAGGT"
       "GATGCAACATACGGAAAACTTACCCTTAAATTTATTTGCACTACTGGAAAACTACCTGTTCCATGGCCAACACTTGTCACTACTTTCTCTTATGGTGTTCAATGCTTTT"
       "CAAGATACCCAGATCATATGAAACAGCATGACTTTTTCAAGAGTGCCATGCCCGAAGGTTATGTACAGGAAAGAACTATATTTTTCAAAGATGACGGGAACTACAAGA"
       "CACGTGCTGAAGTCAAGTTTGAAGGTGATACCCTTGTTAATAGAATCGAGTTAAAAGGTATTGATTTTAAAGAAGATGGAAACATTCTTGGACACAAATTGGAATACAA"
       "CTATAACTCACACAATGTATACATCATGGCAGACAAACAAAAGAATGGAATCAAAGTTAACTTCAAAATTAGACACAACATTGAAGATGGAAGCGTTCAACTAGCAGAC"
       "CATTATCAACAAAATACTCCAATTGGCGATGGCCCTGTCCTTTTACCAGACAACCATTACCTGTCCACACAATCTGCCCTTTCGAAAGATCCCAACGAAAAGAGAGACCA"
       "CATGGTCCTTCTTGAGTTTGTAACAGCTGCTGGGATTACACATGGCATGGATGAACTATACAAATAA")


def gfp():
    return ">GFP (practice gene)\n" + GFP


def design(template, product_min, product_max, tm_opt):
    """Returns (text_report, echo_code). Errors come back as ("Error: ...", "")."""
    from echo.lib import bio
    try:
        seq = bio.seq_of(template, "design")
        if len(seq) < 60:
            return ("Paste a DNA template of at least 60 bases (FASTA or plain A C G T).", "")
        lo, hi, tm = int(product_min or 100), int(product_max or 1000), float(tm_opt or 60)
        hi = min(hi, len(seq))
        lo = min(lo, hi)
        p = bio.design_primers(seq, product_min=lo, product_max=hi, tm_opt=tm)
        pcr = bio._pcr_program(p["forward"], p["reverse"], p["product"])
    except Exception as e:  # noqa: BLE001  (shown to the user)
        return ("Error: %s" % e, "")
    lines = [
        "TEMPLATE  %d bp  ·  GC %s%%" % (len(seq), bio.gc(seq)),
        "",
        "FORWARD  5'-%s-3'" % p["forward"],
        "  %d nt  ·  GC %s%%  ·  Tm %s °C  ·  starts at base %d" % (len(p["forward"]), p["gc_forward"], p["tm_forward"], p["forward_start"]),
        "",
        "REVERSE  5'-%s-3'" % p["reverse"],
        "  %d nt  ·  GC %s%%  ·  Tm %s °C  ·  ends at base %d" % (len(p["reverse"]), p["gc_reverse"], p["tm_reverse"], p["reverse_end"]),
        "",
        "PRODUCT  %d bp  (base %d to %d)" % (p["product"], p["forward_start"], p["reverse_end"]),
        "",
    ]
    if p["problems"]:
        lines.append("WATCH OUT")
        lines += ["  - " + x for x in p["problems"]]
    else:
        lines.append("✓ Both primers pass every check")
        lines.append("  (length, GC, Tm, 3' clamp, runs, hairpin, dimer)")
    lines += ["", "PCR PROGRAM (Taq)", pcr]
    code = PRIMER_CODE % (seq, lo, hi, tm)
    return ("\n".join(lines), code)


PRIMER_CODE = """# Primer design in Echo - the same thing the Primer screen did
set template to bio.dna("%s")
set pair to bio.design_primers(template, product_min: %d, product_max: %d, tm_opt: %s)

say "Forward: {pair.forward}  GC {pair.gc_forward}%%  Tm {pair.tm_forward} °C"
say "Reverse: {pair.reverse}  GC {pair.gc_reverse}%%  Tm {pair.tm_reverse} °C"
say "Product: {pair.product} bp"
if length(pair.problems) == 0 then
    say "Both primers pass every check."
else
    say "Watch out:", pair.problems
end
say bio.pcr_program(pair.forward, pair.reverse, pair.product)
"""


# ---------------------------------------------------------------- Echo Mobile: lessons
LESSONS = [
    ("1. Say hello", "say shows something on the screen. Text goes in \"double quotes\". Lines starting with # are notes for people; Echo skips them.",
     '# my first program\nsay "Hello, I am learning Echo!"\nsay 2 + 3\n'),
    ("2. Boxes (variables)", "set puts a value in a named box. Use the name later. Put code inside { } in text to show a value.",
     'set name to "Reno"\nset age to 19\nset age to age + 1\nsay "{name} will be {age}"\n'),
    ("3. Asking", "ask shows a question and stores the answer. Numbers you type become numbers.",
     'ask "How many samples?" into n\nsay "You have {n} samples, so {n * 2} tubes with duplicates"\n'),
    ("4. Decisions", "if ... then ... end runs code only when something is true. else if and else add more choices.",
     'set gc to 52\nif gc < 40 then\n    say "GC too low"\nelse if gc > 60 then\n    say "GC too high"\nelse\n    say "GC is good for a primer"\nend\n'),
    ("5. Loops", "repeat runs code a number of times. for i from ... to ... counts. while repeats while something is true.",
     'repeat 3 times\n    say "PCR!"\nend\nset copies to 1\nfor cycle from 1 to 10\n    set copies to copies * 2\nend\nsay "After 10 cycles: {copies} copies"\n'),
    ("6. Lists", "A list keeps many values in order. Positions start at 0. for each goes through every item.",
     'set bases to ["A", "C", "G", "T"]\nsay bases[0], length(bases)\nadd "N" to bases\nfor each b in bases\n    say "base", b\nend\n'),
    ("7. Your own functions", "define makes a new command. return gives back the answer. Types (number, dna ...) are optional.",
     'define double(x: number) -> number\n    return x * 2\nend\nsay double(21)\n'),
    ("8. DNA", "The bio module knows biology. bio.dna cleans a sequence, bio.gc gives GC %, bio.translate makes protein.",
     'set gene to bio.dna("ATG GCC ATT GTA ATG GGC TGA")\nsay "GC:", bio.gc(gene), "%"\nsay "Reverse complement:", bio.reverse_complement(gene)\nsay "Protein:", bio.translate(gene)\n'),
    ("9. Primers", "bio.tm gives the melting temperature (nearest-neighbour). bio.primer_check lists problems; empty means good.",
     'set primer to "TCAGTGGAGAGGGTGAAGGTGATGC"\nsay "Tm:", bio.tm(primer), "°C   GC:", bio.gc(primer), "%"\nset problems to bio.primer_check(primer)\nif length(problems) == 0 then\n    say "Good primer"\nelse\n    say problems\nend\n'),
    ("10. Records", "record makes your own type with named fields, like a lab form.",
     'record Primer(name: text, seq: dna)\nset p to Primer("GFP-F", "TCAGTGGAGAGGGTGAAGGTGATGC")\nsay p.name, "Tm", bio.tm(p.seq)\n'),
    ("11. Mistakes", "try ... catch catches an error so the program keeps going. Every error has a code like E401.",
     'try\n    say 10 / 0\ncatch problem\n    say "Caught:", problem.code, problem.message\nend\nsay "Still running"\n'),
]


def lesson_titles():
    return [t for t, _, _ in LESSONS]


def lesson(i):
    t, note, code = LESSONS[int(i)]
    return "# " + t + "\n# " + note + "\n\n" + code
