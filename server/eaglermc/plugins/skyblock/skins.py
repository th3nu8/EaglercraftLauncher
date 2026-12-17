#!/usr/bin/env python3
"""Draws the 64x64 skins for the SkyBlock NPCs into images/skins/<npc id>.png (served by the Panes server).
Run from the repo root:  python3 server/eaglermc/plugins/skyblock/skins.py"""
import os, random
from PIL import Image

OUT = os.path.join(os.path.dirname(__file__), '..', '..', '..', '..', 'images', 'skins')

# part -> (x, y, w, h, d) of the cuboid's net in the 64x64 layout
PARTS = {'head': (0, 0, 8, 8, 8), 'hat': (32, 0, 8, 8, 8), 'body': (16, 16, 8, 12, 4), 'rarm': (40, 16, 4, 12, 4),
         'rleg': (0, 16, 4, 12, 4), 'larm': (32, 48, 4, 12, 4), 'lleg': (16, 48, 4, 12, 4), 'jacket': (16, 32, 8, 12, 4)}

def faces(part):
    x, y, w, h, d = PARTS[part]
    return {'top': (x + d, y, w, d), 'bottom': (x + d + w, y, w, d), 'right': (x, y + d, d, h), 'front': (x + d, y + d, w, h),
            'left': (x + d + w, y + d, d, h), 'back': (x + d + w + d, y + d, w, h)}

def rect(im, r, color, rows=None, noise=8, seed=0):
    x, y, w, h = r
    rnd = random.Random(seed + x * 7 + y * 13)
    for j in range(h):
        if rows and not (rows[0] <= j < rows[1]): continue
        for i in range(w):
            c = tuple(max(0, min(255, v + rnd.randint(-noise, noise))) for v in color[:3]) + (255,)
            im.putpixel((x + i, y + j), c)

def paint(im, part, color, rows=None, only=None, seed=0, noise=8):
    for f, r in faces(part).items():
        if only and f not in only: continue
        if rows is not None and f in ('top', 'bottom'): 
            if (f == 'top' and rows[0] > 0) or (f == 'bottom' and rows[1] < PARTS[part][3]): continue
            rect(im, r, color, None, noise, seed)
        else: rect(im, r, color, rows, noise, seed)

def px(im, part, face, i, j, color):
    x, y, w, h = faces(part)[face]
    im.putpixel((x + i, y + j), tuple(color) + (255,))

def hexc(s): return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))

def skin(o):
    im = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    sk, hair, shirt, pants, shoes = hexc(o['skin']), hexc(o['hair']), hexc(o['shirt']), hexc(o['pants']), hexc(o.get('shoes', '3b2a1e'))
    sleeve = hexc(o.get('sleeve', o['shirt']))
    seed = sum(map(ord, o['id']))
    paint(im, 'head', sk, seed=seed, noise=5)
    # hair: top, back and the upper rows of the sides/front
    paint(im, 'head', hair, only=['top'], seed=seed)
    paint(im, 'head', hair, only=['back'], rows=(0, 8 if o.get('long') else 6), seed=seed)
    for f in ('left', 'right'): paint(im, 'head', hair, only=[f], rows=(0, 7 if o.get('long') else 3), seed=seed)
    if not o.get('bald'): paint(im, 'head', hair, only=['front'], rows=(0, 2), seed=seed)
    eye = hexc(o.get('eyes', '3a6ea5'))
    for i in (1, 5):
        px(im, 'head', 'front', i, 4, (240, 240, 240)); px(im, 'head', 'front', i + 1, 4, eye)
    px(im, 'head', 'front', 3, 6, tuple(int(v * 0.7) for v in sk)); px(im, 'head', 'front', 4, 6, tuple(int(v * 0.7) for v in sk))
    if o.get('beard'):
        bc = hexc(o['beard'])
        for i in range(1, 7):
            for j in (6, 7): px(im, 'head', 'front', i, j, bc)
        px(im, 'head', 'front', 3, 5, bc); px(im, 'head', 'front', 4, 5, bc)
    # body
    paint(im, 'body', shirt, seed=seed)
    for a in ('rarm', 'larm'):
        paint(im, a, sk, seed=seed, noise=5)
        paint(im, a, sleeve, rows=(0, 12 if o.get('longsleeve', True) else 4), seed=seed)
        if o.get('gloves'): paint(im, a, hexc(o['gloves']), rows=(10, 12), seed=seed)
    for l in ('rleg', 'lleg'):
        paint(im, l, pants, seed=seed)
        paint(im, l, shoes, rows=(10, 12), seed=seed)
    if o.get('belt'):
        for f in ('front', 'back', 'left', 'right'): paint(im, 'body', hexc(o['belt']), only=[f], rows=(9, 10), seed=seed)
    if o.get('apron'):
        x, y, w, h = faces('body')['front']
        rect(im, (x + 1, y + 3, 6, 9), hexc(o['apron']), noise=6)
        x, y, w, h = faces('rleg')['front']; rect(im, (x, y, 4, 5), hexc(o['apron']), noise=6)
        x, y, w, h = faces('lleg')['front']; rect(im, (x, y, 4, 5), hexc(o['apron']), noise=6)
    if o.get('robe'):
        for l in ('rleg', 'lleg'): paint(im, l, hexc(o['robe']), rows=(0, 10), seed=seed)
    if o.get('stripe'):
        x, y, w, h = faces('body')['front']; rect(im, (x + 3, y, 2, 12), hexc(o['stripe']), noise=4)
    if o.get('buttons'):
        x, y, w, h = faces('body')['front']
        for j in (2, 5, 8): im.putpixel((x + 4, y + j), hexc(o['buttons']) + (255,))
    # hats live on the second (hat) layer
    hat = o.get('hat')
    if hat:
        hc = hexc(o['hatcolor'])
        if hat in ('cap', 'helmet', 'hood', 'crown', 'straw', 'wizard', 'bandana'):
            paint(im, 'hat', hc, only=['top'], seed=seed)
            rows = {'cap': (0, 2), 'helmet': (0, 3), 'hood': (0, 8), 'crown': (0, 2), 'straw': (0, 2), 'wizard': (0, 3), 'bandana': (0, 2)}[hat]
            for f in ('front', 'back', 'left', 'right'):
                paint(im, 'hat', hc, only=[f], rows=rows if f != 'back' or hat != 'hood' else (0, 8), seed=seed)
            if hat == 'hood':   # leave the face open
                x, y, w, h = faces('hat')['front']
                for j in range(2, 8):
                    for i in range(1, 7): im.putpixel((x + i, y + j), (0, 0, 0, 0))
            if hat == 'helmet' and o.get('lamp'):
                x, y, w, h = faces('hat')['front']; im.putpixel((x + 3, y + 1), (255, 240, 120, 255)); im.putpixel((x + 4, y + 1), (255, 240, 120, 255))
            if hat == 'crown':
                x, y, w, h = faces('hat')['front']
                for i in range(0, 8, 2): im.putpixel((x + i, y), (0, 0, 0, 0))
                im.putpixel((x + 3, y + 1), (220, 30, 60, 255))
    return im

N = [
    dict(id='guide', skin='e0ac69', hair='6b4423', shirt='3a8fd6', pants='2c3e50', stripe='ffffff', eyes='2e7d32'),
    dict(id='banker', skin='f1c27d', hair='2b2b2b', shirt='1c1c1c', pants='1c1c1c', stripe='f5f5f5', buttons='d4af37', shoes='111111', hat='cap', hatcolor='1c1c1c'),
    dict(id='bazaar', skin='c68642', hair='111111', shirt='e67e22', pants='5d4037', belt='3e2723', hat='bandana', hatcolor='c0392b', beard='111111'),
    dict(id='auction', skin='f1c27d', hair='9e9e9e', shirt='6a1b9a', pants='212121', buttons='ffd54f', beard='bdbdbd', hat='cap', hatcolor='4a148c'),
    dict(id='blacksmith', skin='d29a63', hair='3e2723', shirt='795548', pants='4e342e', apron='3e2723', beard='3e2723', longsleeve=False, gloves='5d4037', bald=True),
    dict(id='enchanter', skin='f3d1b5', hair='b39ddb', shirt='4527a0', pants='311b92', robe='4527a0', hat='wizard', hatcolor='5e35b1', long=True, eyes='9c27b0'),
    dict(id='alchemist', skin='e8b98e', hair='2e7d32', shirt='1b5e20', pants='33691e', robe='2e7d32', belt='c0a060', long=True, eyes='76ff03'),
    dict(id='weaponsmith', skin='c68642', hair='212121', shirt='9e9e9e', pants='424242', belt='5d4037', apron='616161', beard='212121'),
    dict(id='armorsmith', skin='e0ac69', hair='8d6e63', shirt='b0bec5', sleeve='90a4ae', pants='607d8b', hat='helmet', hatcolor='b0bec5'),
    dict(id='adventurer', skin='e0ac69', hair='a1887f', shirt='558b2f', pants='6d4c41', belt='3e2723', hat='hood', hatcolor='33691e'),
    dict(id='builder', skin='f1c27d', hair='5d4037', shirt='ff8f00', pants='1565c0', stripe='ffeb3b', hat='helmet', hatcolor='fdd835'),
    dict(id='petshop', skin='ffdbac', hair='ff8a65', shirt='f48fb1', pants='5c6bc0', long=True, eyes='4caf50'),
    dict(id='fisherman', skin='d29a63', hair='bdbdbd', shirt='0277bd', pants='37474f', shoes='263238', beard='bdbdbd', hat='cap', hatcolor='fbc02d'),
    dict(id='slayer', skin='c68642', hair='111111', shirt='212121', pants='1a1a1a', belt='b71c1c', gloves='b71c1c', hat='hood', hatcolor='111111', eyes='d50000'),
    dict(id='dungeon', skin='bfa58a', hair='424242', shirt='37474f', pants='263238', robe='212121', hat='hood', hatcolor='263238', eyes='ff1744'),
    dict(id='fairy', skin='ffe0f0', hair='f8bbd0', shirt='f06292', pants='f48fb1', long=True, eyes='e040fb', hat='crown', hatcolor='ffd700', shoes='ec407a'),
    dict(id='cookie', skin='ffdbac', hair='ffcc80', shirt='ffffff', pants='8d6e63', apron='f8bbd0', long=True, hat='cap', hatcolor='ffffff'),
    dict(id='librarian', skin='e0ac69', hair='9e9e9e', shirt='5d4037', pants='3e2723', buttons='ffd54f', beard='e0e0e0', bald=True),
    dict(id='farmer', skin='d29a63', hair='8d6e63', shirt='c62828', sleeve='1565c0', pants='1565c0', belt='5d4037', hat='straw', hatcolor='e6c35c', beard='8d6e63'),
    dict(id='lumberjack', skin='d29a63', hair='bf360c', shirt='b71c1c', stripe='212121', pants='3e2723', beard='bf360c', hat='cap', hatcolor='c62828'),
    dict(id='miner', skin='c68642', hair='3e2723', shirt='5d4037', pants='37474f', belt='212121', hat='helmet', hatcolor='f9a825', lamp=True, beard='3e2723'),
    dict(id='goldforger', skin='e0ac69', hair='ffb300', shirt='ff8f00', pants='5d4037', apron='6d4c41', gloves='ffca28', beard='ffb300'),
    dict(id='deepwalker', skin='bfa58a', hair='212121', shirt='283593', pants='1a237e', belt='9e9e9e', hat='helmet', hatcolor='455a64', lamp=True),
    dict(id='gravekeeper', skin='bdbdbd', hair='616161', shirt='212121', pants='212121', beard='9e9e9e', hat='cap', hatcolor='111111', eyes='9e9e9e'),
    dict(id='arachnologist', skin='f1c27d', hair='4e342e', shirt='eeeeee', pants='455a64', buttons='212121', eyes='1565c0'),
    dict(id='ranger', skin='e0ac69', hair='795548', shirt='33691e', pants='3e2723', belt='5d4037', hat='hood', hatcolor='1b5e20'),
    dict(id='firewarden', skin='c68642', hair='d84315', shirt='bf360c', pants='3e2723', gloves='212121', hat='helmet', hatcolor='e64a19', eyes='ff6d00'),
    dict(id='voidseeker', skin='d1c4e9', hair='12005e', shirt='1a0033', pants='12005e', robe='1a0033', hat='hood', hatcolor='311b92', eyes='e040fb'),
]

if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    for o in N: skin(o).save(os.path.join(OUT, o['id'] + '.png'))
    print('wrote', len(N), 'skins to', os.path.normpath(OUT))
