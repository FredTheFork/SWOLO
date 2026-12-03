# SWOLO design system

The current cross-platform design specification and screen-by-screen implementation and verification checklist live in [design/README.md](../design/README.md). The canonical semantic tokens are in [design/tokens.json](../design/tokens.json); generated native mirrors are checked by `python3 scripts/check_design.py`.

An earlier independent design explored warm paper, coral, and blue-green. That palette and its native implementations have been superseded by the later shared monochrome light/dark direction. The earlier document and implementation remain available in Git history (commit `4e0db77`), but their completed screen checklist did not establish native build, device, or accessibility verification. Refer to [IMPLEMENTATION_STATUS.md](../IMPLEMENTATION_STATUS.md) for current evidence and limitations.
