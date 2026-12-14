#!/usr/bin/env python3
"""Puts versions/src/touch-1.12.js into versions/eaglercraft1-12.html, between the panes-touch markers
(added before the Panes launch options the first time). Run from the repo root after editing the controls."""
import os
root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
html_path = os.path.join(root, 'versions', 'eaglercraft1-12.html')
js = open(os.path.join(root, 'versions', 'src', 'touch-1.12.js'), 'rb').read()
if b'</script' in js.lower():
    raise SystemExit('touch-1.12.js must not contain </script>')
s = open(html_path, 'rb').read()
START, END = b'// panes-touch:start\n', b'// panes-touch:end\n'
block = START + js.rstrip(b'\n') + b'\n' + END
if START in s:
    a = s.index(START); b = s.index(END, a) + len(END)
    s = s[:a] + block + s[b:]
else:
    anchor = b'// Panes: on phones and tablets this 1.12 port starts the game behind'
    if s.count(anchor) != 1:
        raise SystemExit('anchor not found')
    s = s.replace(anchor, block + b'\n' + anchor)
open(html_path, 'wb').write(s)
print('touch controls built into', html_path)
