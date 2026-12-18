# Usage: python3 tools/great_sword_texture.py src/main/resources/assets/combat_motion/models/item/iron_great_sword.json src/main/resources/assets/combat_motion
import json, random
from PIL import Image

# Geometry in model pixels (16 = one block). Every face gets its own 1:1 area in a 64x64 texture.
CUBES = {
  'pommel': ((6.5,-1.5,6.5),(9.5,0,9.5)),
  'grip':   ((7,0,7),(9,7,9)),
  'guard':  ((3,7,6.5),(13,9,9.5)),
  'blade':  ((5,9,7.5),(11,29,8.5)),
  'tip':    ((6,29,7.5),(10,31,8.5)),
  'point':  ((7,31,7.6),(9,32,8.4)),
}
# face -> (u, v) top-left in texture pixels; size follows the cube face.
LAYOUT = {
  'blade':  {'north':(0,0),'south':(6,0),'east':(12,0),'west':(13,0),'up':(14,0),'down':(14,1)},
  'tip':    {'north':(20,0),'south':(24,0),'east':(28,0),'west':(29,0),'up':(20,2),'down':(24,2)},
  'point':  {'north':(32,0),'south':(34,0),'east':(36,0),'west':(37,0),'up':(32,1),'down':(34,1)},
  'guard':  {'north':(0,24),'south':(10,24),'east':(20,24),'west':(23,24),'up':(0,26),'down':(10,26)},
  'grip':   {'north':(30,24),'south':(32,24),'east':(34,24),'west':(36,24),'up':(38,24),'down':(40,24)},
  'pommel': {'north':(44,24),'south':(47,24),'east':(50,24),'west':(53,24),'up':(44,26),'down':(47,26)},
}

def face_size(name, face):
    (x1,y1,z1),(x2,y2,z2) = CUBES[name]
    w = {'north':x2-x1,'south':x2-x1,'east':z2-z1,'west':z2-z1,'up':x2-x1,'down':x2-x1}[face]
    h = {'north':y2-y1,'south':y2-y1,'east':y2-y1,'west':y2-y1,'up':z2-z1,'down':z2-z1}[face]
    return w, h

# Palettes taken from the vanilla sword textures: outline, dark, shadow, mid, light, highlight.
PAL = {
 'iron':      dict(out='#181818', dark='#444444', shadow='#6b6b6b', mid='#969696', light='#bebebe', hi='#d8d8d8', white='#ffffff'),
 'diamond':   dict(out='#082520', dark='#0e3f36', shadow='#156355', mid='#1e8a77', light='#2bc7ac', hi='#33ebcb', white='#a4fdf0'),
 'netherite': dict(out='#231012', dark='#322727', shadow='#4a2940', mid='#51444e', light='#5d565d', hi='#706770', white='#867b86'),
}
WOOD = dict(out='#281e0b', dark='#493615', mid='#684e1e', light='#896727')
GOLD = dict(out='#3f2e0e', dark='#825d16', mid='#dc9613', light='#e9b115', hi='#fdff76')

def hexc(h): return tuple(int(h[i:i+2],16) for i in (1,3,5)) + (255,)

def paint(mat):
    P = {k:hexc(v) for k,v in PAL[mat].items()}
    W = {k:hexc(v) for k,v in WOOD.items()}
    G = {k:hexc(v) for k,v in GOLD.items()}
    img = Image.new('RGBA',(64,64),(0,0,0,0)); px = img.load()
    rnd = random.Random(7)
    def rect(u,v,w,h,fn):
        for y in range(int(h)):
            for x in range(int(w)):
                px[u+x, v+y] = fn(x, y, int(w), int(h))

    # Blade faces 6x20, row 0 = tip end. Columns: outline | sharp edge | light | fuller | mid | outline.
    def blade(x, y, w, h, mirror=False):
        c = w-1-x if mirror else x
        if c == 0: col = P['dark']
        elif c == w-1: col = P['out']
        elif c == 1: col = P['white'] if (y % 5) else P['hi']
        elif c == 2: col = P['hi'] if y < 3 else P['light']
        elif c == 3: col = P['shadow'] if 2 <= y <= h-4 else P['mid']   # fuller groove
        else: col = P['mid'] if rnd.random() > 0.15 else P['light']
        if y == h-1: col = P['dark']                                     # where the blade meets the guard
        return col
    u,v = LAYOUT['blade']['north']; rect(u,v,6,20, lambda x,y,w,h: blade(x,y,w,h))
    u,v = LAYOUT['blade']['south']; rect(u,v,6,20, lambda x,y,w,h: blade(x,y,w,h,True))
    u,v = LAYOUT['blade']['east'];  rect(u,v,1,20, lambda x,y,w,h: P['white'] if y % 4 else P['hi'])   # sharp edge
    u,v = LAYOUT['blade']['west'];  rect(u,v,1,20, lambda x,y,w,h: P['shadow'])                       # back of blade
    for f in ('up','down'):
        u,v = LAYOUT['blade'][f]; rect(u,v,6,1, lambda x,y,w,h: P['light'] if 0 < x < w-1 else P['dark'])

    # Tip and point: tapering, brightest along the edge.
    def tip(x,y,w,h):
        if x == 0 or x == w-1: return P['out']
        return P['white'] if x == 1 else P['light']
    for f in ('north','south'):
        u,v = LAYOUT['tip'][f]; rect(u,v,4,2, tip)
        u,v = LAYOUT['point'][f]; rect(u,v,2,1, lambda x,y,w,h: P['hi'])
    for f in ('east','west','up','down'):
        w,h = face_size('tip',f); u,v = LAYOUT['tip'][f]; rect(u,v,max(1,w),max(1,h), lambda x,y,w,h: P['light'])
        w,h = face_size('point',f); u,v = LAYOUT['point'][f]; rect(u,v,max(1,w),max(1,h), lambda x,y,w,h: P['hi'])

    # Guard: material, with a gold inlay line, dark outline.
    def guard(x,y,w,h):
        if y == 0: return P['hi']
        if y == h-1: return P['out']
        if x == 0 or x == w-1: return P['dark']
        return G['light'] if x in (w//2-1, w//2) else P['mid']
    for f in ('north','south'):
        u,v = LAYOUT['guard'][f]; rect(u,v,10,2, guard)
    for f in ('east','west'):
        u,v = LAYOUT['guard'][f]; rect(u,v,3,2, lambda x,y,w,h: P['dark'] if y else P['light'])
    for f in ('up','down'):
        u,v = LAYOUT['guard'][f]; rect(u,v,10,3, lambda x,y,w,h: (G['light'] if x in (4,5) else (P['light'] if f=='up' else P['dark'])) if 0<x<w-1 else P['out'])

    # Grip: wrapped leather in stick browns.
    def grip(x,y,w,h):
        band = (y + x) % 3
        return [W['dark'], W['mid'], W['light']][band] if y not in (0,) else G['mid']
    for f in ('north','south','east','west'):
        u,v = LAYOUT['grip'][f]; rect(u,v,2,7, grip)
    for f in ('up','down'):
        u,v = LAYOUT['grip'][f]; rect(u,v,2,2, lambda x,y,w,h: W['dark'])

    # Pommel: gold-capped material.
    for f in ('north','south','east','west'):
        u,v = LAYOUT['pommel'][f]; rect(u,v,3,2, lambda x,y,w,h: G['hi'] if (x==1 and y==0) else (G['mid'] if y==0 else G['dark']))
    for f in ('up','down'):
        u,v = LAYOUT['pommel'][f]; rect(u,v,3,3, lambda x,y,w,h: G['light'] if x==1 and y==1 else G['dark'])
    return img

def model(mat, display):
    els = []
    for name,(a,b) in CUBES.items():
        faces = {}
        for f,(u,v) in LAYOUT[name].items():
            w,h = face_size(name,f)
            faces[f] = {'uv':[u/4, v/4, (u+w)/4, (v+h)/4], 'texture':'#0'}
        els.append({'name':name,'from':list(a),'to':list(b),'faces':faces})
    return {'texture_size':[64,64], 'textures':{'0':f'combat_motion:item/{mat}_great_sword','particle':f'combat_motion:item/{mat}_great_sword'},
            'elements':els, 'display':display}

if __name__ == '__main__':
    import sys
    old = json.load(open(sys.argv[1]))
    root = sys.argv[2]
    for mat in PAL:
        paint(mat).save(f'{root}/textures/item/{mat}_great_sword.png')
        json.dump(model(mat, old['display']), open(f'{root}/models/item/{mat}_great_sword.json','w'), indent=1)
    sheet = Image.new('RGBA',(64*3,64),(70,70,70,255))
    for i,mat in enumerate(PAL): sheet.alpha_composite(paint(mat),(i*64,0))
    sheet.resize((64*3*5,64*5),Image.NEAREST).save('/tmp/gs_tex_sheet.png')
