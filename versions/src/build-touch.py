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
# A read-only peek into the game for the controls (window.panesGameInfo): what the crosshair is on and what the held
# item does when used. The names are this build's compiled names for Minecraft's fields, found by inspecting it:
#   H0O = Minecraft, .dBN = objectMouseOver, .uf = typeOfHit (H0P MISS, H0m BLOCK, H0Q ENTITY)
#   .cNQ = player, .dG = inventory, .kV = currentItem, .ft.bb.c6.data = mainInventory, stack.I = item
#   item.ctn(stack) = getItemUseAction (KMu EAT, KMs DRINK, Ls7 BOW, KMw BLOCK)
INFO = (b'/*panes-gameinfo*/$rt_globals.panesGameInfo=function(){try{var mc=H0O;if(!mc)return null;'
        b'var r=mc.dBN,t=r?r.uf:null,o={target:t===H0Q?"entity":t===H0m?"block":"miss",action:"none"};'
        b'var p=mc.cNQ,inv=p&&p.dG,l=inv&&inv.ft&&inv.ft.bb&&inv.ft.bb.c6,st=l&&l.data[inv.kV],it=st&&st.I;'
        b'if(it&&typeof it.ctn==="function"){var a=it.ctn(st);o.action=a===KMu?"eat":a===KMs?"drink":a===Ls7?"bow":a===KMw?"block":"none";}'
        b'return o;}catch(e){return null;}};/*panes-gameinfo-end*/')
ANCHOR = b'$rt_exports.main.javaException=$rt_javaException;'
if b'/*panes-gameinfo*/' in s:
    a = s.index(b'/*panes-gameinfo*/'); b = s.index(b'/*panes-gameinfo-end*/', a) + len(b'/*panes-gameinfo-end*/')
    s = s[:a] + INFO + s[b:]
else:
    if s.count(ANCHOR) != 1:
        raise SystemExit('game info anchor not found')
    s = s.replace(ANCHOR, ANCHOR + INFO)
open(html_path, 'wb').write(s)
print('touch controls built into', html_path)
