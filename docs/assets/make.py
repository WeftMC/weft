#!/usr/bin/env python3
"""Draws the pictures of the README, each for the light and the dark theme of GitHub: python3 docs/assets/make.py

A new version, or a new release of one: change VERSIONS and NEXT, run this, done. It draws the cards and writes the
two parts of README.md between the comments "versions" and "sources". No fonts and no libraries are needed.

The branch of another version has a short README with two of these pictures:  make.py 1.20.1 <folder of that branch>
The picture that chats show for a link, to be turned into social.png, 1280x640:  make.py social <file.svg>
"""
import glob
import os
import re
import sys

REPO = 'https://github.com/jayden0903/weft'
VERSIONS = [  # Minecraft, state ('' when it is no longer a beta), Java, tag of the release
    ('1.21.4', 'Beta 4', 'Java 21', '1.21.4-beta.4'),
    ('1.20.1', 'Beta 3', 'Java 17 or newer', '1.20.1-beta.3'),
]
NEXT = ['1.21.11', '26.2', '26.3', '26.4.1']  # in the making

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = "system-ui, -apple-system, 'Segoe UI', 'Noto Sans', Helvetica, Arial, sans-serif"
# stone: the three faces of a block of another server, top, right, left. land: the same for the opening picture.
THEMES = {
    'light': dict(ink='#1f2328', soft='#59636e', line='#d1d9e0', panel='#f6f8fa', track='#e6eaef', top='#ff7a3d', thread='#e5481f', shade='#b93512',
                  stone=('#b7c0ca', '#97a2ae', '#7b8794'), land=('#dde3e9', '#c3cbd4', '#a9b3be')),
    'dark': dict(ink='#f0f6fc', soft='#9198a1', line='#3d444d', panel='#151b23', track='#1e252e', top='#ff8f59', thread='#ff6b3d', shade='#c4431b',
                 stone=('#8b949e', '#6e7781', '#4d555f'), land=('#3a424c', '#2b323b', '#20262e')),
}
WIDTH = 720    # of a picture as wide as the page. On a phone it is shown half as large, so no text is smaller than 24.
RADIUS = 16    # of the corners of the opening picture and of the cards
GAP = 14       # between the opening picture and the cards, and between two cards


def mark(c, x, y, size=100.0, threads=3, gap=0.075):
    """A block whose three faces are made of threads. x, y: the corner where they meet. size: twice the length of an edge."""
    e = size / 2
    a, b, down = (e * 0.866, -e / 2), (-e * 0.866, -e / 2), (0, e)  # the three edges that leave that corner
    round_ = 0.024 * size
    o = ['<g stroke-linejoin="round" stroke-width="%.2f">' % round_]
    for across, along, color in ((a, b, c['top']), (down, a, c['thread']), (b, down, c['ink'])):
        for i in range(threads):
            s0 = i / threads + gap * (0.55 if i else 0.75)
            s1 = (i + 1) / threads - gap * (0.55 if i < threads - 1 else 0.1)
            corners = ((s0, 0.055), (s1, 0.055), (s1, 0.985), (s0, 0.985))
            o.append('<path d="M%sz" fill="%s" stroke="%s"/>' % (
                ' '.join('%.2f %.2f' % (x + across[0] * s + along[0] * l, y + across[1] * s + along[1] * l) for s, l in corners), color, color))
    return ''.join(o) + '</g>'


def word(c):
    """weft: one bar runs through the f and the t."""
    return ('<g fill="{0}"><path d="M-1.100 0H10.800L18.920 31 26.820 0H38.180L46.080 31 54.200 0H66.100L53.500 48H38.530L32.500 24.300 26.470 48H11.500z"/>'
            '<path fill-rule="evenodd" d="M126.450 30.250A28 28 0 1 0 118.250 44.880L110.370 36.510A16.500 16.500 0 0 1 83.580 30.250zM83.580 18.750A16.500 16.500 0 0 1 114.520 18.750z"/></g>'
            '<path d="M165 -18.300H160.500A14 14 0 0 0 146.500 -4.300V48M185.500 -14V28.300A14 14 0 0 0 199.500 42.300H206M134 5.750H206" fill="none" stroke="{0}" stroke-width="11.500"/>').format(c['ink'])


def icon(folder, c):
    """For places that show one picture on any background. The small one has fewer threads, so that 16 pixels are enough."""
    for name, size, threads, gap in (('icon', 390, 3, 0.075), ('icon-small', 440, 2, 0.13)):
        with open(os.path.join(folder, name + '.svg'), 'w') as f:
            f.write('<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 512 512" role="img" aria-label="Weft">\n'
                    '<rect width="512" height="512" rx="112" fill="#0d1117"/>\n' + mark(c, 256, 256, size, threads, gap) + '\n</svg>\n')


def write(path, width, height, label, parts, style=''):
    with open(path, 'w') as f:
        f.write('<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" viewBox="0 0 %d %d" role="img" aria-label="%s" font-family="%s">\n%s%s\n</svg>\n'
                % (width, height, width, height, label, FONT, style and '<style>%s</style>\n' % style, '\n'.join(parts)))


def picture(folder, name, width, height, label, body, style=''):
    for theme, c in THEMES.items():
        write(os.path.join(folder, '%s-%s.svg' % (name, theme)), width, height, label, body(c), style)


def text(x, y, size, color, words, weight=400, anchor='start'):
    return '<text x="%.1f" y="%.1f" font-size="%d" font-weight="%d" fill="%s" text-anchor="%s">%s</text>' % (x, y, size, weight, color, anchor, words)


# The opening picture: land made of the blocks of the logo. One digit is the height of one block, the first line is the back.
LAND = ['0123322211',
        '0112322111',
        '0112221110',
        '0011111100',
        '0001111000',
        '0000000000',
        '0000000000']
ROW = 3  # the row of blocks with the orange threads


def opening(height=300, radius=RADIUS, edge=35, right=49.7, down=53.5, y=0):
    """edge: of a block. right, down: how far the nearest corner of the land is from the right and the lower edge. y: moves the text."""
    def body(c):
        x0, y0 = WIDTH - right, height + down
        a, b = (edge * 0.866, -edge / 2), (-edge * 0.866, -edge / 2)
        hexagon = [(0, edge), (a[0], a[1] + edge), a, (0, -edge), b, (b[0], b[1] + edge)]
        yield '<defs><clipPath id="panel"><rect width="%d" height="%d" rx="%d"/></clipPath>' % (WIDTH, height, radius)
        for name, colors in (('land', c['land']), ('thread', (c['top'], c['thread'], c['land'][2]))):
            yield '<g id="%s"><path d="M%sz" fill="%s"/>%s</g>' % (name, ' '.join('%.2f %.2f' % corner for corner in hexagon), c['panel'],
                                                                 mark(dict(zip(('top', 'thread', 'ink'), colors)), 0, 0, edge * 2))
        yield '</defs><g clip-path="url(#panel)"><rect width="%d" height="%d" fill="%s"/>' % (WIDTH, height, c['panel'])
        blocks = [(i, j, int(digit)) for j, line in enumerate(reversed(LAND)) for i, digit in enumerate(line)]
        for i, j, top in sorted(blocks, key=lambda block: -block[0] - block[1]):
            for h in range(-1, top + 1):
                left, up = x0 + i * a[0] + j * b[0], y0 + i * a[1] + j * b[1] - h * edge
                if left - a[0] < WIDTH and up - edge < height:
                    yield '<use href="#%s" x="%.1f" y="%.1f"/>' % ('thread' if i == ROW and h == top else 'land', left, up)
        yield '</g><g transform="translate(40 %d) scale(1.12)">' % (y + 34) + mark(c, 43.3, 50) + '<g transform="translate(116 30)">' + word(c) + '</g></g>'
        yield text(40, y + 212, 32, c['ink'], 'Same plugins, shorter ticks', 650)
        yield text(40, y + 250, 24, c['soft'], 'A Minecraft server forked from Paper')
    return body


def state_and_java(state, java):
    return ', '.join(part for part in (state, java) if part)


def cards(folder, versions):
    """One card for each version, two in a row. Of an odd number the first one gets a whole row."""
    for old in glob.glob(os.path.join(folder, 'version-*.svg')):
        os.remove(old)
    for i, (version, state, java, tag) in enumerate(versions):
        wide = is_wide(i, versions)
        width = WIDTH if wide else (WIDTH - GAP) // 2
        # The gap between two cards is inside the pictures, so that two together are exactly as wide as the page.
        x = 0 if wide or (i - len(versions)) % 2 == 0 else GAP // 2

        def body(c):
            middle = GAP + 62
            yield '<rect x="%.1f" y="%.1f" width="%.1f" height="124.5" rx="%d" fill="%s" stroke="%s" stroke-width="1.5"/>' % (x + 0.75, GAP + 0.75, width - 1.5, RADIUS, c['panel'], c['line'])
            yield text(x + 25, GAP + 64, 54, c['ink'], version, 700)
            yield text(x + 26, GAP + 101, 26, c['soft'], state_and_java(state, java))
            down = middle if wide else GAP + 45
            yield ('<g transform="translate(%d %d)"><circle r="25" fill="%s"/><path d="M0 -11V6M-7.500 -1L0 6.500 7.500 -1M-10 12H10" fill="none" stroke="#fff" stroke-width="3.200" '
                   'stroke-linecap="round" stroke-linejoin="round"/></g>' % (x + width - 49, down, c['thread']))
            if wide:
                yield text(width - 92, middle + 9, 26, c['ink'], 'Download', 600, 'end')
        picture(folder, 'version-' + version, WIDTH if wide else WIDTH // 2, GAP + 126, 'Minecraft ' + version, body)


def is_wide(i, versions):
    return i == 0 and len(versions) % 2 == 1


def town(folder, rows):
    """One second of each server. A block is one tick, and there is room for 20."""
    left, step, line, width = 82, 24.6, 42, 640

    def body(c):
        yield '<defs>'
        for kind, colors in (('weft', (c['top'], c['thread'], c['shade'])), ('stone', c['stone']), ('room', (c['track'],) * 3)):
            yield '<g id="%s">%s</g>' % (kind, mark(dict(zip(('top', 'thread', 'ink'), colors)), 0, 0, step / 0.866, 2, 0.11))
        yield '</defs>'
        for r, (name, ticks) in enumerate(rows):
            y, ours = line * r + line / 2, name == 'Weft'
            yield text(0, y + 9, 25, c['ink'], name, 700 if ours else 400)
            yield '<clipPath id="ticks%d"><path d="M%d %.1fh%.1fv%dh-%.1fz"/></clipPath>' % (r, left, y - line / 2, step * ticks, line, step * ticks)
            at = ['x="%.1f" y="%.1f"' % (left + step * (i + 0.5), y) for i in range(20)]
            yield ''.join('<use href="#room" %s/>' % place for place in at[int(ticks):])
            yield '<g clip-path="url(#ticks%d)">%s</g>' % (r, ''.join('<use href="#%s" %s/>' % ('weft' if ours else 'stone', place) for i, place in enumerate(at) if i < ticks))
            yield text(width, y + 9, 27, c['ink'], '%g' % ticks, 700, 'end')
    picture(folder, 'town', width, line * len(rows), '400 players in a town, ticks per second: ' + ', '.join('%s %g' % row for row in rows), body)


# The sketch. Pieces of one tick in the order in which Paper does them, in milliseconds: p plugin, w other work, r repeated for nothing.
# About half is repeated, because most of the gain is work that is left out, not work that is shared (docs/benchmarks.md).
PIECES = [('w', 2.4), ('r', 3.0), ('p', 2.6), ('r', 2.6), ('w', 2.0), ('r', 3.2), ('w', 2.6), ('r', 2.2), ('p', 3.0), ('r', 3.0), ('w', 2.2), ('r', 2.8), ('w', 2.4),
          ('r', 2.4), ('p', 2.2), ('w', 2.0), ('r', 3.4), ('w', 2.6), ('r', 2.4), ('p', 2.2), ('r', 3.0), ('w', 2.2), ('r', 2.6), ('w', 2.4), ('r', 2.4), ('w', 2.2)]
CORES, LIMIT, KEPT = 4, 50, 6.7  # KEPT: so much of the other work stays on the first core, which is done last
CYCLE, HOLD, CLEAR, PLAY = 11.0, 3.0, 0.5, 4.6  # seconds: complete picture, pieces fade, one tick passes, complete picture again


def shared():
    """What Weft does with the pieces: leaves out the repeated ones, keeps plugins on the first core, gives most of the others to the core that is free first."""
    ends, out, kept = [0.0] * CORES, [], 0.0
    for kind, ms in sorted((piece for piece in PIECES if piece[0] != 'r'), key=lambda piece: piece[0] != 'p'):
        core = 0
        if kind == 'w':
            if kept + ms <= KEPT:
                kept += ms
            else:
                core = ends.index(min(ends[1:]), 1)
        out.append((core, ends[core], kind, ms))
        ends[core] += ms
    return out, max(ends)


def sketch(folder):
    left, scale, lane, step, second = 92, 9.2, 22, 28, 176  # second: how far Weft is below Paper
    paper, last = [], 0.0
    for kind, ms in PIECES:
        paper.append((0, last, kind, ms))
        last += ms
    weft, done = shared()
    rules = {}

    def seen_from(ms):
        """The class of everything that is there from the moment when the tick is ms old."""
        key, start = 't%d' % round(ms * 10), HOLD + CLEAR + ms / last * PLAY
        rules[key] = '@keyframes %s{0%%,%.2f%%{opacity:1}%.2f%%,%.2f%%{opacity:0}%.2f%%,to{opacity:1}}.%s{animation-name:%s}' % (
            key, 100 * HOLD / CYCLE, 100 * (HOLD + CLEAR) / CYCLE, 100 * start / CYCLE, 100 * start / CYCLE + 1.6, key, key)
        return key

    def repeated(x, y, width, height, c):
        return '<rect x="%.1f" y="%.1f" width="%.1f" height="%.1f" rx="3" fill="%s" fill-opacity=".22" stroke="%s" stroke-width="2" stroke-dasharray="4 3"/>' % (x + 1, y + 1, width - 2, height - 2, c['stone'][1], c['soft'])

    def body(c):
        for y, name, note, pieces, color in ((24, 'Paper', 'one core does the whole tick', paper, c['stone'][1]), (24 + second, 'Weft', 'less work, shared by the cores', weft, c['thread'])):
            yield text(0, y, 27, c['ink'], name, 700)
            yield text(left, y, 25, c['soft'], note)
            for core in range(CORES):
                yield '<rect x="%d" y="%d" width="%d" height="%d" rx="4" fill="%s"/>' % (left, y + 18 + core * step, WIDTH - left, lane, c['track'])
                yield text(0, y + 37 + core * step, 24, c['soft'], 'core %d' % (core + 1))
            for core, start, kind, ms in pieces:
                x, w, t = left + start * scale, ms * scale - 3, y + 18 + core * step
                yield '<g class="%s">%s</g>' % (seen_from(start + ms), repeated(x, t, w, lane, c) if kind == 'r' else
                                               '<rect x="%.1f" y="%d" width="%.1f" height="%d" rx="4" fill="%s"/>' % (x, t, w, lane, c['ink'] if kind == 'p' else color))
        x, bottom = left + LIMIT * scale, 24 + second + 18 + 3 * step + lane
        yield '<path d="M%.1f 34V%d" stroke="%s" stroke-width="2.500"/>' % (x, bottom + 4, c['ink'])
        yield text(x, 24, 25, c['ink'], '50 ms', 700, 'middle') + text(WIDTH, 24, 25, c['soft'], 'too late', 400, 'end')
        yield '<g class="%s">%s</g>' % (seen_from(done), text(left + done * scale + 12, 24 + second + 37.5, 25, c['ink'], 'done', 700))
        y = bottom + 42
        yield '<rect x="0" y="%d" width="20" height="20" rx="4" fill="%s"/>' % (y - 18, c['ink']) + text(30, y, 24, c['soft'], 'plugins')
        yield ''.join('<rect x="%d" y="%d" width="20" height="20" rx="4" fill="%s"/>' % (x, y - 18, color) for x, color in ((140, c['stone'][1]), (164, c['thread']))) + text(194, y, 24, c['soft'], 'other work')
        yield repeated(340, y - 18, 20, 20, c) + text(370, y, 24, c['soft'], 'repeated, Weft leaves it out')
        height = 3 * step + lane
        yield '<path class="now" d="M%d 42v%dM%d %dv%d" stroke="%s" stroke-width="2" opacity="0"/>' % (left, height, left, 42 + second, height, c['soft'])

    list(body(THEMES['light']))  # fills rules
    begin, end = 100 * (HOLD + CLEAR) / CYCLE, 100 * (HOLD + CLEAR + PLAY) / CYCLE
    style = ('[class]{animation:%.0fs linear infinite}' % CYCLE + ''.join(rules.values())
             + '@keyframes now{0%%,%.2f%%{opacity:0;transform:none}%.2f%%{opacity:1;transform:none}%.2f%%{opacity:1;transform:translateX(%.0fpx)}%.2f%%,to{opacity:0;transform:translateX(%.0fpx)}}.now{animation-name:now}'
             % (begin - 1, begin, end, last * scale, end + 2, last * scale)
             + '@media(prefers-reduced-motion:reduce){[class]{animation:none}}')
    picture(folder, 'sketch', WIDTH, 374, 'The work of one tick on Paper and on Weft', body, style)


def put(readme, name, part):
    """Writes a part of README.md, between the comments <!-- name ... --> and <!-- /name -->."""
    with open(readme) as f:
        old = f.read()
    new, times = re.subn(r'(<!-- %s\b[^\n]*-->\n).*?(<!-- /%s -->)' % (name, name), lambda m: m[1] + part + '\n' + m[2], old, flags=re.S)
    if times != 1:
        sys.exit('%s: the comments "%s" and "/%s" must be there once' % (readme, name, name))
    with open(readme, 'w') as f:
        f.write(new)


def put_cards(readme, versions):
    # No space between two cards, or they would not fit into one line.
    put(readme, 'versions', ''.join(
        '<a href="%s/releases/tag/%s"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/version-%s-dark.svg">'
        '<img src="docs/assets/version-%s-light.svg" alt="Download Weft for Minecraft %s. %s." width="%d%%"></picture></a>'
        % (REPO, tag, version, version, version, state_and_java(state, java), 100 if is_wide(i, versions) else 50) for i, (version, state, java, tag) in enumerate(versions)))


def put_sources(readme):
    coming = [v for v in NEXT if v not in [version[0] for version in VERSIONS]]
    parts = ['In the making: ' + ', '.join(coming)] if coming else []
    parts += ['<a href="%s/releases">All releases</a>' % REPO,
              'Source:&nbsp;' + ', '.join('<a href="%s/tree/ver/%s">ver/%s</a>' % (REPO, v[0], v[0]) for v in VERSIONS)]
    put(readme, 'sources', '<p align="center">\n  <sub>' + ' · '.join(parts) + '</sub>\n</p>')


if sys.argv[1:2] == ['social']:
    write(sys.argv[2], WIDTH, 360, 'Weft', opening(360, 0, edge=40, right=27, down=62, y=30)(THEMES['dark']))
elif sys.argv[1:]:
    one, folder = [v for v in VERSIONS if v[0] == sys.argv[1]], sys.argv[2]
    assets = os.path.join(folder, 'docs', 'assets')
    os.makedirs(assets, exist_ok=True)
    picture(assets, 'opening', WIDTH, 300, 'Weft', opening())
    cards(assets, one)
    put_cards(os.path.join(folder, 'README.md'), one)
else:
    page = os.path.join(HERE, '..', '..', 'README.md')
    icon(HERE, THEMES['dark'])
    picture(HERE, 'opening', WIDTH, 300, 'Weft', opening())
    cards(HERE, VERSIONS)
    town(HERE, [('Weft', 20), ('Paper', 6), ('Leaf', 6.6), ('Folia', 0.9)])
    sketch(HERE)
    put_cards(page, VERSIONS)
    put_sources(page)
