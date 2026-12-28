"""Turns the app's Android window layouts into HTML, so that the simulator shows the real settings pages."""
import glob, html, json, os, re, sys, xml.etree.ElementTree as ET
RES = sys.argv[1]; OUT = sys.argv[2]
A = '{http://schemas.android.com/apk/res/android}'; APP = '{http://schemas.android.com/apk/res-auto}'
strings, colors, styles, dimens = {}, {}, {}, {}
def text(e): return ''.join(e.itertext())
for folder in ('values', 'values-fr'):
    for f in sorted(glob.glob(f'{RES}/{folder}/*.xml')):
        for e in ET.parse(f).getroot():
            n = e.get('name')
            if e.tag == 'string': strings[n] = text(e)
            elif e.tag == 'color': colors[n] = text(e)
            elif e.tag == 'dimen': dimens[n] = text(e)
            elif e.tag == 'style': styles[n] = ((e.get('parent') or '').split('/')[-1], {i.get('name').replace('android:', ''): text(i) for i in e})
def say(v):
    v = v or ''
    if v.startswith('@string/'): v = strings.get(v[8:], v[8:])
    v = v.strip()
    if len(v) > 1 and v[0] == v[-1] == '"': v = v[1:-1]
    v = v.replace("\\'", "'").replace('\\"', '"').replace('\\u0020', ' ').replace('\\@', '@').replace('\\?', '?')
    v = re.sub(r'\\u([0-9a-fA-F]{4})', lambda m: chr(int(m[1], 16)), v)
    return html.escape(re.sub(r'\s*\n\s*', ' ', v)).replace('\\n', '<br>')
def rgba(v):
    v = v.lstrip('#')
    if len(v) == 3: v = ''.join(c * 2 for c in v)
    if len(v) == 8: return 'rgba(%d,%d,%d,%.3f)' % (int(v[2:4], 16), int(v[4:6], 16), int(v[6:], 16), int(v[:2], 16) / 255)
    return '#' + v
def color(v):
    """(normal, selected)"""
    if not v or v == '@null': return None, None
    if v.startswith('#'): return rgba(v), None
    n = v.split('/')[-1]
    if n == 'transparent': return 'transparent', None
    if v.startswith('@android:'): return {'white': '#fff', 'black': '#000'}.get(n), None
    if n in colors: return color(colors[n])
    f = f'{RES}/color/{n}.xml'
    if os.path.exists(f):
        a = b = None
        for i in ET.parse(f).getroot():
            c = color(i.get(A + 'color'))[0]
            if i.get(A + 'state_selected') == 'true' or i.get(A + 'state_checked') == 'true': b = c
            elif not any(k.startswith(A + 'state_') for k in i.attrib): a = c
        return a, b
    return None, None
def px(v, d=0):
    if v is None: return d
    if v.startswith('@dimen/'): v = dimens.get(v[7:], '0')
    m = re.match(r'-?[\d.]+', v)
    return float(m[0]) if m else d
def shape(e):
    s = []
    for c in e:
        if c.tag == 'solid': s.append('background:' + (color(c.get(A + 'color'))[0] or 'none'))
        if c.tag == 'stroke' and px(c.get(A + 'width')): s.append('box-shadow:inset 0 0 0 %gpx %s' % (px(c.get(A + 'width')), color(c.get(A + 'color'))[0]))
        if c.tag == 'gradient': s.append('background:' + (color(c.get(A + 'startColor'))[0] or 'none'))
        if c.tag == 'corners':
            r = px(c.get(A + 'radius')); q = [px(c.get(A + k), r) for k in ('topLeftRadius', 'topRightRadius', 'bottomRightRadius', 'bottomLeftRadius')]
            s.append('border-radius:' + ' '.join('%gpx' % x for x in q))
    if e.get(A + 'shape') == 'oval': s.append('border-radius:50%')
    return ';'.join(s)
def vector(n, tint, size=None):
    f = f'{RES}/drawable/{n}.xml'
    if not os.path.exists(f): return ''
    e = ET.parse(f).getroot()
    if e.tag != 'vector': return ''
    w, h = e.get(A + 'viewportWidth'), e.get(A + 'viewportHeight'); p = ''
    for c in e.iter('path'):
        fill = tint or color(c.get(A + 'fillColor'))[0] or 'none'; stroke = color(c.get(A + 'strokeColor'))[0]
        p += f'<path d="{c.get(A + "pathData")}" fill="{fill if c.get(A + "fillColor") else "none"}"' + (f' stroke="{tint or stroke}" stroke-width="{c.get(A + "strokeWidth")}"' if stroke else '') + '/>'
    q = size or px(e.get(A + 'width'), 24)
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="{q:g}" height="{q:g}" viewBox="0 0 {w} {h}">{p}</svg>'
def drawable(v):
    """(normal, selected) CSS"""
    if not v or v == '@null': return '', ''
    if '/' not in v or v.startswith('@color') or v.startswith('#') or v.startswith('@android:color'):
        c = color(v)[0]; return ('background:' + c if c else ''), ''
    f = f'{RES}/drawable/{v.split("/")[-1]}.xml'
    if not os.path.exists(f): return '', ''
    e = ET.parse(f).getroot()
    if e.tag == 'shape': return shape(e), ''
    if e.tag == 'layer-list': return next((shape(s) for s in e.iter('shape')), ''), ''
    if e.tag == 'ripple': s = next(e.iter('shape'), None); return (shape(s) if s is not None else ''), ''
    if e.tag == 'selector':
        a = b = ''
        for i in e:
            s = i.find('shape'); css = shape(s) if s is not None else drawable(i.get(A + 'drawable'))[0]
            if i.get(A + 'state_selected') == 'true' or i.get(A + 'state_checked') == 'true': b = css
            elif not any(k.startswith(A + 'state_') for k in i.attrib): a = css
        return a, b
    return '', ''
def attrs(e):
    out = {}
    def style(n):
        if n in styles: style(styles[n][0]); out.update(styles[n][1])
    style((e.get('style') or '').split('/')[-1])
    for k, v in e.attrib.items(): out[k.replace(A, '').replace(APP, 'app:')] = v
    return out
def pads(a, key, css):
    m = {s: None for s in ('Left', 'Top', 'Right', 'Bottom')}
    for k, sides in ((key, m), (key + 'Horizontal', ('Left', 'Right')), (key + 'Vertical', ('Top', 'Bottom')), (key + 'Start', ('Left',)), (key + 'End', ('Right',)), (key + 'Left', ('Left',)), (key + 'Right', ('Right',)), (key + 'Top', ('Top',)), (key + 'Bottom', ('Bottom',))):
        if k in a:
            for s in sides: m[s] = px(a[k])
    return ['%s-%s:%gpx' % (css, s.lower(), v) for s, v in m.items() if v is not None]
COLOURS = [('#5f6468', 'Gris Andes'), ('#dfe2e4', 'Blanc'), ('#a9adb1', 'Argent'), ('#1b1c1e', 'Noir'), ('#1c4f9c', 'Bleu'), ('#a5161d', 'Rouge'), ('#d8611c', 'Orange'), ('#2f4a3a', 'Vert')]
def node(e, parent):
    if e.tag == 'include':
        e2 = ET.parse(f'{RES}/layout/{e.get("layout").split("/")[-1]}.xml').getroot()
        for k, v in e.attrib.items(): k != 'layout' and e2.set(k, v)
        return node(e2, parent)
    a = attrs(e); tag = e.tag.split('.')[-1]; css = []; cls = []; extra = ''
    vertical = parent == 'column'
    w, h, g = a.get('layout_width', 'wrap_content'), a.get('layout_height', 'wrap_content'), float(a.get('layout_weight', 0))
    for d, v in (('width', w), ('height', h)):
        along = (d == 'height') == vertical and parent in ('row', 'column')
        if v == 'match_parent':
            css.append(f'{d}:100%' if not along or not g else '')
        elif v != 'wrap_content':
            if along and g: pass
            else: css.append(f'{d}:{px(v):g}px')
        elif not along and parent == 'column': css.append('align-self:flex-start' if d == 'width' else '')
    if parent in ('row', 'column'): css.append(f'flex:{g:g} 1 0;min-width:0;min-height:0' if g else 'flex:none' if w != 'match_parent' or vertical else 'flex:1 1 0;min-width:0')
    css += pads(a, 'padding', 'padding') + pads(a, 'layout_margin', 'margin')
    if 'minHeight' in a: css.append('min-height:%gpx' % px(a['minHeight']))
    if 'minWidth' in a: css.append('min-width:%gpx' % px(a['minWidth']))
    if a.get('visibility') in ('gone', 'invisible'): cls.append('gone')
    if a.get('alpha'): css.append('opacity:' + a['alpha'])
    n, sel = drawable(a.get('background')); css.append(n)
    if sel: extra += f' data-on="{html.escape(sel)}" data-off="{html.escape(n)}"'
    grav = a.get('gravity', ''); lg = a.get('layout_gravity', '')
    if 'center' in lg: css.append('align-self:center')
    if 'end' in lg and vertical: css.append('align-self:flex-end')
    i = (a.get('id') or '').split('/')[-1]
    if i: extra += f' data-id="{i}"'
    kids = lambda way: ''.join(node(c, way) for c in e if isinstance(c.tag, str))
    if tag in ('LinearLayout', 'SegmentedControl', 'ScrollView', 'FrameLayout', 'ConstraintLayout', 'RelativeLayout', 'MaterialCardView', 'merge'):
        way = 'column' if a.get('orientation') == 'vertical' or tag not in ('LinearLayout', 'SegmentedControl') else 'row'
        if tag == 'ConstraintLayout': way = 'row'
        css.append('display:flex;flex-direction:' + way)
        mid = 'center' in grav.split('|') or grav == 'center'
        if 'center_vertical' in grav or mid: css.append('align-items:center' if way == 'row' else 'justify-content:center')
        if 'center_horizontal' in grav or mid: css.append('justify-content:center' if way == 'row' else 'align-items:center')
        if way == 'row' and 'center' not in grav: css.append('align-items:stretch' if tag == 'ConstraintLayout' else 'align-items:flex-start')
        if tag == 'SegmentedControl': cls.append('seg')
        if tag == 'ScrollView': cls.append('scroll')
        inner = kids(way)
    elif tag in ('TextView', 'Button', 'AppCompatButton', 'EditText', 'MaterialButton'):
        c, on = color(a.get('textColor')); css.append('color:' + (c or '#fff'))
        if on: extra += f' data-ink="{on}" data-inkoff="{c}"'
        css.append('font-size:%gpx' % px(a.get('textSize'), 16))
        if 'bold' in a.get('textStyle', ''): css.append('font-weight:700')
        if a.get('textAllCaps') == 'true': css.append('text-transform:uppercase')
        if 'letterSpacing' in a: css.append('letter-spacing:%sem' % a['letterSpacing'])
        if 'lineSpacingExtra' in a: css.append('line-height:calc(1.25em + %gpx)' % px(a['lineSpacingExtra']))
        button = 'utton' in tag
        if button: cls.append('btn'); grav = grav or 'center'
        css.append('display:flex;gap:%gpx' % px(a.get('drawablePadding'), 6))
        if 'center_vertical' in grav or grav == 'center': css.append('align-items:center')
        if grav == 'center' or 'center_horizontal' in grav: css.append('justify-content:center;text-align:center')
        if grav.startswith('end'): css.append('justify-content:flex-end')
        if a.get('clickable') == 'true' or i.startswith('tab') or i.startswith('btn'): cls.append('btn')
        icon = vector(a['drawableStart'].split('/')[-1], color(a.get('drawableTint'))[0]) if 'drawableStart' in a else ''
        inner = icon + '<span>' + (say(a.get('text')) or say(a.get('hint')) if tag != 'EditText' else say(a.get('text'))) + '</span>'
        if tag == 'EditText': cls.append('edit')
    elif tag == 'Switch':
        cls.append('sw'); css = [c for c in css if not c.startswith(('width', 'height', 'background'))]; inner = '<i></i>'
    elif tag == 'SeekBar':
        cls.append('seek'); extra += f' data-max="{a.get("max", 100)}" data-min="{a.get("min", 0)}"'; inner = '<u></u><b></b>'
    elif tag in ('ImageButton', 'ImageView'):
        cls.append('btn' if tag == 'ImageButton' else 'pic'); css.append('display:flex;align-items:center;justify-content:center')
        src = (a.get('src') or a.get('app:srcCompat') or '').split('/')[-1]
        inner = vector(src, color(a.get('app:tint') or a.get('tint'))[0]) or {'ic_popup_sync': '⟳', 'ic_media_previous': '⏮', 'ic_media_play': '▶', 'ic_media_next': '⏭'}.get(src, '')
    elif tag == 'BirdseyeCarColorPicker':
        css.append('display:flex;gap:14px;flex-wrap:wrap'); inner = ''.join(f'<div class="car{" on" if k == 0 else ""}" title="{n}" style="background:{c}"></div>' for k, (c, n) in enumerate(COLOURS))
    elif tag == 'ColorSaturationValueView': css.append('background:linear-gradient(to top,#000,transparent),linear-gradient(to right,#fff,#f00)'); inner = ''
    elif tag == 'ColorHueStripView': css.append('background:linear-gradient(to right,#f00,#ff0,#0f0,#0ff,#00f,#f0f,#f00)'); inner = ''
    else: inner = kids('column')
    css = ';'.join(c for c in css if c)
    return f'<div class="{" ".join([*cls, "v"])}"{extra} style="{html.escape(css, quote=True)}">{inner}</div>'
wins = {}
for n in ('dialog_settings', 'dialog_oem_camera_warning', 'dialog_color_picker', 'dialog_ota_download_progress', 'dialog_ota_refresh', 'activity_dashcam_review', 'overlay_dashcam_event'):
    wins[n] = node(ET.parse(f'{RES}/layout/{n}.xml').getroot(), 'column')
json.dump(dict(html=wins, text={k: html.unescape(say(v)) for k, v in strings.items()}), open(OUT, 'w', encoding='utf-8'), ensure_ascii=False)
print({k: len(v) for k, v in wins.items()})
