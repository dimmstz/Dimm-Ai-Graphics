#!/usr/bin/env python3
import pathlib, sys
source = pathlib.Path(sys.argv[1]).read_bytes()
out = pathlib.Path(sys.argv[2])
out.parent.mkdir(parents=True, exist_ok=True)
with out.open("w", encoding="ascii") as f:
    f.write("#pragma once\n#include <cstddef>\n#include <cstdint>\n")
    f.write("static const uint32_t kDimmSharpenShader[] = {\n")
    words = [int.from_bytes(source[i:i+4], "little") for i in range(0, len(source), 4)]
    for i in range(0, len(words), 8):
        f.write("  " + ", ".join(f"0x{v:08x}u" for v in words[i:i+8]) + ",\n")
    f.write("};\nstatic constexpr size_t kDimmSharpenShaderSize = sizeof(kDimmSharpenShader);\n")
