# Echo Mobile

Write and run **Echo** — an English-like programming language for biology — on your Android phone.
The language itself lives in [renaldibosco/echo-lang](https://github.com/renaldibosco/echo-lang); this app
puts it in your pocket.

## Screens

- **⌨ Code** — editor with coloured code, ▶ Run / ■ Stop, ↶ Undo, word buttons that type whole blocks
  (`if … then … end`, `for each … end`, `define …`) with the right indentation, and errors that jump to
  the line and mark it. Examples, Files, Save, Check, Format, Guide, Share, convert to Java / Python.
- **🧬 Primer** — paste a DNA template (FASTA or plain), set product size and Tm, and get the best primer
  pair: GC %, Tm (nearest-neighbour), binding positions, product size, quality checks and a PCR program.
  *Open as Echo code* shows the same design as an Echo program you can run and change.
- **📘 Learn** — 11 short lessons, from `say` to DNA, primers, records and error handling.

## Install

Download the newest APK from the `apk` branch and open it on your phone. Every push to `main` builds a
new one. Each build installs over the last one.

## How it is built

- `app/src/main/java/.../MainActivity.java` — the screens (plain Android views, no extra libraries)
- `app/src/main/python/echo_app.py` — the bridge between the screens and the Echo engine
- Chaquopy runs Python on the phone; CI clones `echo-lang` into `engine/` and packs its `python/echo`
- `tools/test_bridge.py` — checks every lesson and the primer designer before each build

The APK is signed with a test key kept in the repo (`app/echo-mobile-debug.keystore`, password `android`)
so every build can update the previous one. Use a private key for a store release.
