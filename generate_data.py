#!/usr/bin/env python3
"""BuildLord'un Sekmeleri - veri üreticisi (v2).

Geliştirme sırasında bir kez çalıştırılır, sonuç data.json içine gömülür.
Kaynaklar:
 - Sancak harf tarifleri: 256Arts/Minecraft-Letter-Banners (CC0)
 - Kafa dokuları: Random-MC/MinecraftHeads (Minecraft-Heads.com herkese açık API verisi)

Kullanım: generate_data.py <Minecraft-Letter-Banners klasörü> <heads.json> <çıktı data.json>
"""
import json, re, os, sys, collections, colorsys

LB, HD, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
heads = json.load(open(HD, encoding='utf-8'))

def T(h, t): return t in h['tags']
def C(h, c): return h['category'] == c
def anytag(h, tags): return any(t in h['tags'] for t in tags)

# ------------------------------------------------------------------ ortak filtreler
BAD_TAG_PREFIX = ('Pokemon', 'Hypixel', 'Meme', 'Super Mario', "Five Nights", 'Starbucks', 'Mc Donalds',
                  'Youtube', 'Logo', 'Fallout', 'Dragonvale', 'Plants vs', 'Diablo', 'Terraria', 'Wynncraft',
                  'Feed The Beast', 'Vault Hunters', "Tinker's", 'Chaos Cubed', 'Conquest', 'Alcohol',
                  'PetPlugin', 'Starter Pokemon', 'Legendary Pokemon', 'Shiny Pokemon', 'Minecraft April')
BAD_NAME = re.compile(
    r"\b(hitler|nazi|swastika|kkk|isis|nsfw|porn\w*|sex\w*|nude|naked|dildo|penis|vagina|boob\w*|cock|dick|"
    r"cum|fuck\w*|shit|bitch|slut|whore|rape\w*|suicide|cocaine|heroin|meth|weed|marijuana|cannabis|bong|"
    r"joint|beer|wine|vodka|whisk\w*|alcohol|cigar\w*|rum|tequila|liquor|champagne|cocktail|"
    r"mcdonald\w*|starbucks|pokemon|pok[eé]mon|mario|luigi|freddy|nintendo|disney|pepsi|coca|"
    r"twitch|discord|youtube|steam|facebook|instagram|twitter|tiktok|spotify|netflix|"
    r"pikachu|sonic|zelda|naruto|goku|batman|spider\w*man|iron man|stormtrooper|mandalorian|"
    r"skywalker|hatsune|luffy|kratos|walter white|joker|xxx\w*|hello kitty|stitch)\b", re.I)

def ok(h):
    if any(t.startswith(BAD_TAG_PREFIX) for t in h['tags']): return False
    if BAD_NAME.search(h['name']): return False
    return True

def pick(cands, per_name=3, cap=None, key=lambda h: (h['name'].lower(), h['hash'])):
    out, cnt, seen = [], collections.Counter(), set()
    for h in sorted(cands, key=key):
        if h['hash'] in seen: continue
        if cnt[h['name']] >= per_name: continue
        seen.add(h['hash']); cnt[h['name']] += 1; out.append(h)
        if cap and len(out) >= cap: break
    return out

def round_robin(groups, cap):
    """groups: list of listeler; sırayla birer eleman alarak çeşitliliği korur."""
    out, i = [], 0
    while len(out) < cap and any(i < len(g) for g in groups):
        for g in groups:
            if i < len(g) and len(out) < cap:
                out.append(g[i])
        i += 1
    return out

def snake(s):
    s = re.sub(r"[^a-z0-9 ]", "", s.lower().replace("'", ""))
    return "_".join(s.split())

def entry(name, h, k=None, s=None):
    e = {'n': name, 'h': h['hash'] if isinstance(h, dict) else h}
    if k: e['k'] = k
    if s: e['s'] = s
    return e

# ------------------------------------------------------------------ Türkçe sözlükler
COLORS_TR = {  # (en, tr)
 'White': 'Beyaz', 'Orange': 'Turuncu', 'Magenta': 'Eflatun', 'Light Blue': 'Açık Mavi', 'Yellow': 'Sarı',
 'Lime': 'Açık Yeşil', 'Pink': 'Pembe', 'Gray': 'Gri', 'Light Gray': 'Açık Gri', 'Cyan': 'Camgöbeği',
 'Purple': 'Mor', 'Blue': 'Mavi', 'Brown': 'Kahverengi', 'Green': 'Yeşil', 'Red': 'Kırmızı', 'Black': 'Siyah',
}
MATERIAL_TR = {
 'Oak Wood': 'Meşe', 'Stone': 'Taş', 'Cobblestone': 'Kırıktaş', 'Spruce': 'Ladin', 'Birch': 'Huş',
 'Jungle': 'Orman', 'Dirt': 'Toprak', 'Geode': 'Geod', 'Watermelon': 'Karpuz', 'Pumpkin': 'Balkabağı',
 'Plush': 'Peluş', 'Quartz': 'Kuvars', 'Diamond': 'Elmas', 'Ice': 'Buz', 'Rainbow': 'Gökkuşağı',
 'Netherite': 'Netherit', 'Golden': 'Altın', 'Iron': 'Demir', 'Emerald': 'Zümrüt', 'Obsidian': 'Obsidyen',
 'Pale Oak': 'Soluk Meşe', 'Gilded Blackstone': 'Yaldızlı Karataş', 'Dripstone': 'Damlataş',
 'Mangrove Plank': 'Mangrov Tahta', 'Cherry Plank': 'Kiraz Tahta', 'Sculk Sensor': 'Sculk Sensörü',
 'Redstone Block': 'Kızıltaş Bloğu', 'Forest Green': 'Orman Yeşili', 'Monitor': 'Monitör',
 'Chiseled Sandstone': 'Oyma Kumtaşı', 'Red Chiseled Sandstone': 'Oyma Kırmızı Kumtaşı',
 'Smooth Sandstone': 'Düz Kumtaşı', 'Copper': 'Bakır', 'GUI': 'Arayüz', 'Chat': 'Sohbet', 'Lettercube': 'Harf Küpü',
}
for en, tr in COLORS_TR.items(): MATERIAL_TR.setdefault(en, tr)
PREFIXES = sorted(MATERIAL_TR, key=len, reverse=True)

PUNCT_TR = {
 'Exclamation Mark': 'ünlem işareti', 'Question Mark': 'soru işareti', 'Period': 'nokta', 'Comma': 'virgül',
 'Colon': 'iki nokta', 'Semicolon': 'noktalı virgül', 'Minus': 'eksi', 'Plus': 'artı', 'Equals': 'eşittir',
 'Slash': 'eğik çizgi', 'Backslash': 'ters eğik çizgi', 'Apostrophe': 'kesme işareti', 'Quote': 'tırnak işareti',
 'Round Bracket (open)': 'parantez aç', 'Round Bracket (closed)': 'parantez kapa',
 'Square Bracket (open)': 'köşeli parantez aç', 'Square Bracket (closed)': 'köşeli parantez kapa',
 'Curly Bracket (open)': 'küme parantezi aç', 'Curly Bracket (closed)': 'küme parantezi kapa',
 'Ampersand': 've işareti', '@': 'at işareti', 'Octothorpe': 'diyez', 'Percent': 'yüzde işareti',
 'Percent Sign': 'yüzde işareti', 'Dollar': 'dolar işareti', 'Underscore': 'alt çizgi', 'Asterisk': 'yıldız',
 'Degree': 'derece işareti', 'Checkmark': 'onay işareti', 'Heart': 'kalp', 'Star': 'yıldız', 'Note': 'nota',
 'Backward': 'geri', 'Forward': 'ileri', 'Pause': 'duraklat', 'Refresh': 'yenile', 'Blank': 'boş',
 'Arrow Up': 'yukarı ok', 'Arrow Down': 'aşağı ok', 'Arrow Left': 'sol ok', 'Arrow Right': 'sağ ok',
 'Arrow Left Up': 'sol üst ok', 'Arrow Right Up': 'sağ üst ok', 'Arrow Left Down': 'sol alt ok',
 'Arrow Right Down': 'sağ alt ok', 'Arrow': 'ok', 'Backward II': 'geri 2', 'Forward II': 'ileri 2',
}

def split_material(name):
    for p in PREFIXES:
        if name.startswith(p + ' '):
            return p, name[len(p)+1:]
    return None, name

def tr_symbol_name(name):
    mat, rest = split_material(name)
    if mat and rest in PUNCT_TR:
        return f"{MATERIAL_TR[mat]} {PUNCT_TR[rest]}"
    return name

# ------------------------------------------------------------------ SANCAKLAR
FILE2CHAR = {'apostrophe': "'", 'backslash': '\\', 'bracket_left': '[', 'bracket_right': ']', 'caret': '^',
 'colon': ':', 'comma': ',', 'equals': '=', 'exclamation': '!', 'hyphen': '-', 'paren_left': '(',
 'paren_right': ')', 'percent': '%', 'period': '.', 'pipe': '|', 'plus': '+', 'quote': '"',
 'semicolon': ';', 'slash': '/', 'underscore': '_'}
glyph_dir = os.path.join(LB, 'data/letterbanners/function/letters')
glyphs = {}
for f in os.listdir(glyph_dir):
    nm = f[:-len('.mcfunction')]
    if nm == 'space': continue
    ch = FILE2CHAR.get(nm, nm.upper())
    txt = open(os.path.join(glyph_dir, f), encoding='utf-8').read()
    layers = re.findall(r'pattern:"minecraft:([a-z_]+)",color:"\$\((fg|bg)\)"', txt)
    assert layers, f
    glyphs[ch] = [list(x) for x in layers]
order = [chr(c) for c in range(ord('A'), ord('Z')+1)] + [str(i) for i in range(10)]
order += [c for c in "!.,:;-+=/\\'\"()[]%^_|" if c in glyphs]
# İSTEK: her sancağın en sonuna arka plan renginde çerçeve (border) katmanı eklenir
glyph_list = [{'c': c, 'l': glyphs[c] + [['border', 'bg']]} for c in order if c in glyphs]

DYES = [('white','Beyaz',0xF9FFFE), ('light_gray','Açık Gri',0x9D9D97), ('gray','Gri',0x474F52),
 ('black','Siyah',0x1D1D21), ('brown','Kahverengi',0x835432), ('red','Kırmızı',0xB02E26),
 ('orange','Turuncu',0xF9801D), ('yellow','Sarı',0xFED83D), ('lime','Açık Yeşil',0x80C71F),
 ('green','Yeşil',0x5E7C16), ('cyan','Camgöbeği',0x169C9C), ('light_blue','Açık Mavi',0x3AB3DA),
 ('blue','Mavi',0x3C44AA), ('purple','Mor',0x8932B8), ('magenta','Eflatun',0xC74EBD), ('pink','Pembe',0xF38BAA)]
def lum(rgb):
    def ch(v):
        v /= 255
        return v/12.92 if v <= 0.03928 else ((v+0.055)/1.055)**2.4
    return 0.2126*ch((rgb>>16)&255) + 0.7152*ch((rgb>>8)&255) + 0.0722*ch(rgb&255)
def contrast(a, b):
    la, lb = lum(a), lum(b); return (max(la,lb)+0.05)/(min(la,lb)+0.05)
colors = [{'id': i, 'tr': tr, 'fg': 'black' if contrast(rgb,0) >= contrast(rgb,0xFFFFFF) else 'white'}
          for i, tr, rgb in DYES]

tabs = collections.OrderedDict()

# ------------------------------------------------------------------ MİNİ BLOKLAR (vanilla)
blocks = [h for h in heads if C(h,'blocks') and T(h,'Vanilla Block') and not T(h,'Vanilla Item')]
inner = [h for h in blocks if T(h,'Inner Layer Block')]
inner_names = {h['name'] for h in inner}
outer_only = [h for h in blocks if h['name'] not in inner_names and T(h,'Outer Layer Block')]
by = collections.OrderedDict()
for h in sorted(inner + outer_only, key=lambda h: h['name']):
    n = h['name'].strip()
    if n not in by or (T(h,'Inner Layer Block') and not T(by[n],'Inner Layer Block')): by[n] = h
chosen = [h for h in by.values() if '(old design)' not in h['name'] and 'Barrier' not in h['name']]
BLOCK_CATS = [
 ('Ahşap',        lambda h, n: T(h,'Wood')),
 ('Taş',          lambda h, n: T(h,'Stone')),
 ('Maden',        lambda h, n: T(h,'Ore')),
 ('Metal',        lambda h, n: T(h,'Metal')),
 ('Değerli Taş',  lambda h, n: T(h,'Gem')),
 ('Yün',          lambda h, n: T(h,'Wool')),
 ('Cam/Beton/Terrakota', lambda h, n: re.search(r'glass|concrete|terracotta|powder', n)),
 ('Toprak/Doğa',  lambda h, n: re.search(r'dirt|grass|sand|gravel|clay|mud|moss|leaves|snow|ice|mycelium|podzol|farmland|vine|sponge|hay|cactus|mushroom|roots|bush|flower|log', n)),
 ('Nether/End',   lambda h, n: re.search(r'nether|soul|basalt|blackstone|crimson|warped|shroomlight|purpur|obsidian|glowstone|magma|wart|end ', n)),
 ('Deniz/Mağara', lambda h, n: re.search(r'coral|prismarine|sea |kelp|dripstone|amethyst|calcite|tuff|sculk|deepslate', n)),
 ('İşlevsel',     lambda h, n: re.search(r'redstone|piston|dispenser|dropper|observer|hopper|lever|furnace|crafting|table|tnt|note|jukebox|command|spawner|lamp|lantern|barrel|chest|bookshelf|bed|anvil|beacon', n)),
 ('Diğer',        lambda h, n: True),
]
def bucketize(items, cats, key=lambda h: h['name'].lower()):
    """Her kafayı ilk uyan kategoriye koyar; kategoriler sırayla, kategori içi isme göre."""
    groups = [[] for _ in cats]
    for h in items:
        n = h['name'].strip().lower()
        for gi, (_, fn) in enumerate(cats):
            if fn(h, n):
                groups[gi].append(h); break
    out = []
    for g in groups:
        out += sorted(g, key=key)
    return out
chosen = bucketize(chosen, BLOCK_CATS)
lst = []
for h in chosen:
    n = h['name'].strip()
    if '(' in n:
        lst.append(entry(n, h))
    else:
        lst.append(entry(n, h, k='block.minecraft.' + snake(n)))
tabs['blocks'] = lst

# ------------------------------------------------------------------ HARF KAFALARI
LETTER_PUNCT = [('!','Exclamation Mark'),('?','Question Mark'),('.','Period'),(',','Comma'),(':','Colon'),
 (';','Semicolon'),('-','Minus'),('+','Plus'),('=','Equals'),('/','Slash'),('\\','Backslash'),("'",'Apostrophe'),
 ('"','Quote'),('(','Round Bracket (open)'),(')','Round Bracket (closed)'),('[','Square Bracket (open)'),
 (']','Square Bracket (closed)'),('{','Curly Bracket (open)'),('}','Curly Bracket (closed)'),
 ('&','Ampersand'),('@','@'),('#','Octothorpe'),('%','Percent'),('%','Percent Sign'),('$','Dollar'),
 ('_','Underscore'),('*','Asterisk')]
alpha = [h for h in heads if C(h,'alphabet')]
def font_items(tag, prefix, tr_label):
    by = {}
    for h in alpha:
        if T(h, tag) and h['name'].startswith(prefix + ' '):
            by.setdefault(h['name'][len(prefix)+1:], h)
    out = []
    for c in [chr(x) for x in range(65, 91)] + ['Ç','Ö','Ü']:
        if c in by: out.append(entry(f"{tr_label} {c} harfi", by[c]))
    for c in range(10):
        if str(c) in by: out.append(entry(f"{tr_label} {c} rakamı", by[str(c)]))
    used = set()
    for ch, nm in LETTER_PUNCT:
        if nm in by and ch not in used:
            out.append(entry(f"{tr_label} {PUNCT_TR.get(nm, nm)}", by[nm])); used.add(ch)
    return out
lst = font_items('Font (Oak)', 'Oak Wood', 'Meşe') + font_items('Font (Cleanstone)', 'Stone', 'Taş')
for did, tr, _ in DYES:
    en = did.replace('_', ' ').title()
    lst += font_items('Font (%s)' % en, en, f"{tr} Beton")
tabs['letters'] = lst

PROF_TR = {'Woman':'Kadın','Boy':'Erkek Çocuk','Girl':'Kız Çocuk','Man':'Erkek','Knight':'Şövalye','Soldier':'Asker',
 'Knight Helmet':'Şövalye Miğferi','Prince':'Prens','Officer':'Subay','King':'Kral','Astronaut':'Astronot',
 'Captain':'Kaptan','Pirate':'Korsan','Warrior':'Savaşçı','Queen':'Kraliçe','Baby':'Bebek','Princess':'Prenses',
 'Football Player':'Futbolcu','Miner':'Madenci','Pilot':'Pilot','Clown':'Palyaço','Hazmat Suit':'Koruyucu Tulum',
 'Aristocratic':'Soylu','Police Officer':'Polis','Samurai':'Samuray','Diver':'Dalgıç','Astronaut Helmet':'Astronot Miğferi',
 'Viking':'Viking','Plague Doctor':'Veba Doktoru','Masked Man':'Maskeli Adam','Construction Worker':'İnşaat İşçisi',
 'Jester':'Soytarı','Thief':'Hırsız','Santa Claus':'Noel Baba','Wizard':'Büyücü','Gamer Boy':'Oyuncu Çocuk',
 'Helmet':'Miğfer','Aristocrat':'Aristokrat','Dwarf':'Cüce','Engineer':'Mühendis','Monk':'Keşiş','Nerd':'İnek',
 'Assassin':'Suikastçı','Bandit':'Haydut','Witch':'Cadı','Chef':'Aşçı','Guard':'Muhafız','Man with Mask':'Maskeli Erkek',
 'Nomad':'Göçebe','Grandpa':'Dede','Baker':'Fırıncı','Crusader':'Haçlı','Man with Gas Mask':'Gaz Maskeli Erkek',
 'Beggar':'Dilenci','Farmer':'Çiftçi','Ninja':'Ninja','Builder':'İnşaatçı','Cowboy':'Kovboy','Cultist':'Tarikatçı',
 'Scientist':'Bilim İnsanı','Military Officer':'Askeri Subay','Professor':'Profesör','Roman Soldier':'Romalı Asker',
 'Detective':'Dedektif','Nurse':'Hemşire','Merchant':'Tüccar','Pharaoh':'Firavun','Artist':'Ressam','Gamer':'Oyuncu',
 'Nun':'Rahibe','Sailor':'Denizci','Masked Woman':'Maskeli Kadın','Masked Boy':'Maskeli Çocuk','Diver Boy':'Dalgıç Çocuk',
 'Steve':'Steve','Alex':'Alex','Hispanic Man':'Esmer Erkek','Mongolian':'Moğol'}
HAIR_TR = {'brown':'kahverengi','black':'siyah','blond':'sarı','white':'beyaz','gray':'gri','golden':'altın',
 'ginger':'kızıl','pink':'pembe','blue':'mavi','red':'kırmızı','purple':'mor','green':'yeşil'}
def hair_suffix(h):
    for t in h['tags']:
        m = re.fullmatch(r'Hair \((\w+)\)', t)
        if m and m.group(1) in HAIR_TR: return f" ({HAIR_TR[m.group(1)]} saç)"
    return ''

# ------------------------------------------------------------------ İNSANLAR (kategorik)
HUMAN_CATS = [
 ('Aile', ['Baby','Boy','Girl','Woman','Man','Grandpa','Hispanic Man','Steve','Alex','Gamer','Gamer Boy','Nerd','Mongolian']),
 ('Meslekler', ['Miner','Chef','Baker','Farmer','Nurse','Engineer','Scientist','Professor','Builder','Construction Worker',
                'Artist','Detective','Police Officer','Pilot','Astronaut','Astronaut Helmet','Diver','Diver Boy','Sailor',
                'Football Player','Merchant','Hazmat Suit']),
 ('Savaşçılar', ['Knight','Knight Helmet','Soldier','Warrior','Samurai','Viking','Roman Soldier','Crusader','Guard','Ninja',
                 'Assassin','Officer','Military Officer','Captain','Helmet']),
 ('Soylular', ['King','Queen','Prince','Princess','Aristocrat','Aristocratic']),
 ('Fantastik', ['Wizard','Witch','Pirate','Pharaoh','Jester','Clown','Plague Doctor','Santa Claus','Dwarf','Monk','Nun',
                'Cultist','Thief','Bandit','Beggar','Nomad','Cowboy']),
 ('Maskeliler', ['Masked Man','Masked Woman','Masked Boy','Man with Mask','Man with Gas Mask']),
]
hum = [h for h in heads if C(h,'humans') and h['name'].strip() in PROF_TR and ok(h)]
buckets = collections.defaultdict(list)
for h in sorted(hum, key=lambda h: h['hash']):
    buckets[(h['name'].strip(), hair_suffix(h))].append(h)
out = []
for _, names in HUMAN_CATS:
    for nm in names:
        for (bn, suf), hs in sorted(buckets.items(), key=lambda kv: kv[0][1]):
            if bn != nm: continue
            limit = 5 if nm in ('Woman','Boy','Girl','Man') else 4
            for h in hs[:limit]:
                out.append(entry(PROF_TR[nm] + suf, h))
tabs['humans'] = out[:900]

# ------------------------------------------------------------------ CANAVARLAR (kategorik)
MON_TAGS = ['Vanilla Mob','Creeper','Enderman','Slime (Vanilla)','Zombie (Vanilla)','Skeleton (Vanilla)']
cands = [h for h in heads if h['category'] in ('monsters','humanoid') and anytag(h, MON_TAGS) and ok(h)
         and not T(h,'Transparent Head')]
MON_CATS = [
 ('Creeper',  lambda h, n: T(h,'Creeper')),
 ('Zombi',    lambda h, n: T(h,'Zombie (Vanilla)')),
 ('İskelet',  lambda h, n: T(h,'Skeleton (Vanilla)')),
 ('Enderman', lambda h, n: T(h,'Enderman')),
 ('Slime',    lambda h, n: T(h,'Slime (Vanilla)')),
 ('Diğer',    lambda h, n: True),
]
mon_caps = {0: 130, 1: 130, 2: 130, 3: 110, 4: 110, 5: 300}
picked = pick(cands, per_name=2)
groups = [[] for _ in MON_CATS]
for h in picked:
    n = h['name'].strip().lower()
    for gi, (_, fn) in enumerate(MON_CATS):
        if fn(h, n): groups[gi].append(h); break
out = []
for gi, g in enumerate(groups):
    for h in sorted(g, key=lambda h: h['name'].lower())[:mon_caps[gi]]:
        n = h['name'].strip(); m = re.match(r'^([^(]+?)(\s*\(.*\))?$', n)
        base, suf = m.group(1).strip(), (m.group(2) or '').strip()
        out.append(entry(n, h, k='entity.minecraft.' + snake(base), s=(' ' + suf) if suf else None) if base else entry(n, h))
tabs['monsters'] = out

# ------------------------------------------------------------------ YİYECEKLER (kategorik)
fc = [h for h in heads if h['category'] in ('food-drinks','plants') and ok(h) and not T(h,'Decaying (organic)')]
FOOD_CATS = [   # (ad, etiketler, üst sınır)
 ('Vanilla',  ['Vanilla Food'], 80),
 ('Meyve',    ['Fruit','Berry'], 130),
 ('Sebze',    ['Vegetable'], 100),
 ('Et',       ['Meat'], 80),
 ('Yemek',    ['Meal','Fast Food','Sushi','Cheese','Egg','Sliced'], 150),
 ('Tatlı',    ['Pastries and Sweets','Candy','Chocolate','Ice Cream'], 220),
 ('İçecek',   ['Drink'], 110),
]
out, used = [], set()
for _, tags, cap in FOOD_CATS:
    g = [h for h in pick([h for h in fc if anytag(h, tags) and h['hash'] not in used], per_name=2)]
    for h in g[:cap]:
        used.add(h['hash']); out.append(entry(h['name'].strip(), h))
tabs['food'] = out

# ------------------------------------------------------------------ ELEKTRONİK (kategorik)
ec = [h for h in heads if C(h,'decoration') and anytag(h, ['Device','Monitor']) and ok(h)
      and not T(h,'Figurine (Human)') and not T(h,'Figurine (Humanoid)')]
ELEC_CATS = [
 ('Telefon',     lambda h, n: re.search(r'phone|telephone|abiphone|walkie', n)),
 ('Bilgisayar',  lambda h, n: re.search(r'computer|laptop|keyboard|mouse|pc\b|tablet|console|gaming|server|router|hard drive|disk', n)),
 ('Ekran',       lambda h, n: T(h,'Monitor') or re.search(r'tv|television|screen|monitor|display', n)),
 ('Kamera',      lambda h, n: re.search(r'camera|camcorder|webcam|projector', n)),
 ('Ses',         lambda h, n: re.search(r'speaker|radio|headphone|microphone|jukebox|boombox|amplifier|record player|gramophone', n)),
 ('Saat',        lambda h, n: re.search(r'clock|watch|timer|alarm', n)),
 ('Diğer',       lambda h, n: True),
]
groups = [[] for _ in ELEC_CATS]
for h in pick(ec, per_name=2):
    n = h['name'].strip().lower()
    for gi, (_, fn) in enumerate(ELEC_CATS):
        if fn(h, n): groups[gi].append(h); break
tabs['electronics'] = [entry(h['name'].strip(), h) for g in groups for h in sorted(g, key=lambda h: h['name'].lower())[:220]]

# ------------------------------------------------------------------ DEKORATİF BLOKLAR (vanilla işlevsel bloklar)
dc = [h for h in heads if C(h,'decoration') and T(h,'Vanilla Block') and ok(h) and 'Test Block' not in h['name']]
DECO_CATS = [
 ('Çalışma blokları', lambda h, n: re.search(r'crafting|furnace|smoker|anvil|grindstone|loom|stonecutter|smithing|cartography|fletching|lectern|composter|brewing|cauldron|enchanting|jukebox|bell', n)),
 ('Depolama',         lambda h, n: re.search(r'chest|barrel|shulker|ender chest|decorated pot|vault', n)),
 ('Kızıltaş',         lambda h, n: re.search(r'piston|observer|dispenser|dropper|hopper|lever|button|redstone|repeater|comparator|command|daylight|target|tnt|note|pressure|tripwire|rail|sculk|crafter|lightning', n)),
 ('Aydınlatma',       lambda h, n: re.search(r'lamp|lantern|torch|candle|glowstone|sea lantern|beacon|campfire|shroomlight|froglight|light', n)),
 ('Mobilya',          lambda h, n: re.search(r'bed|bookshelf|flower pot|door|trapdoor|sign|banner|carpet|head|skull|frame|pot', n)),
 ('Diğer',            lambda h, n: True),
]
groups = [[] for _ in DECO_CATS]
for h in pick(dc, per_name=3):
    n = h['name'].strip().lower()
    for gi, (_, fn) in enumerate(DECO_CATS):
        if fn(h, n): groups[gi].append(h); break
tabs['deco'] = [entry(h['name'].strip(), h) for g in groups for h in sorted(g, key=lambda h: h['name'].lower())]

# ------------------------------------------------------------------ DEKORATİF BLOKLAR 2 (vanilla'da olmayanlar, etikete göre)
D2_TAGS = ['Book','Chest','Jar','Bucket','Flowerpot','Bag','Treasure','Storage (other)','Kitchen','Cloth','Art','Present']
d2 = [h for h in heads if C(h,'decoration') and not T(h,'Vanilla Block') and ok(h)]
out, used = [], set()
for t in D2_TAGS:
    g = pick([h for h in d2 if T(h,t) and h['hash'] not in used], per_name=2)
    for h in g[:100]:
        used.add(h['hash']); out.append(entry(h['name'].strip(), h))
tabs['deco2'] = out

# ------------------------------------------------------------------ YILBAŞI / CADILAR BAYRAMI (kategorik)
def themed(cands, cats, per_cat):
    groups = [[] for _ in cats]
    for h in pick(cands, per_name=3):
        n = h['name'].strip().lower()
        for gi, (_, fn) in enumerate(cats):
            if fn(h, n): groups[gi].append(h); break
    return [entry(h['name'].strip(), h) for g in groups for h in sorted(g, key=lambda h: h['name'].lower())[:per_cat]]
XMAS_CATS = [
 ('İnsanlar',  lambda h, n: re.search(r'santa|elf|claus|reindeer|snowman|angel|krampus|mrs', n)),
 ('Hediyeler', lambda h, n: re.search(r'present|gift|box|sack|stocking', n)),
 ('Süsler',    lambda h, n: re.search(r'ornament|ball|bauble|star|bell|wreath|candle|lantern|light|garland|bow|ribbon|sock', n)),
 ('Ağaç',      lambda h, n: re.search(r'tree|fir|pine|spruce', n)),
 ('Yiyecek',   lambda h, n: re.search(r'cookie|candy|cane|gingerbread|cake|chocolate|cocoa|milk|pie|pudding|sweet|cupcake|sundae', n)),
 ('Kış',       lambda h, n: re.search(r'snow|ice|winter|flake|sled|mitten|scarf|hat|igloo|penguin|polar', n)),
 ('Diğer',     lambda h, n: True),
]
HALL_CATS = [
 ('Kabaklar',  lambda h, n: re.search(r'pumpkin|jack|lantern', n)),
 ('Cadılar',   lambda h, n: re.search(r'witch|cauldron|broom|potion|wizard|spell|hat', n)),
 ('Canavarlar',lambda h, n: re.search(r'ghost|skeleton|skull|zombie|vampire|mummy|monster|demon|devil|reaper|grim|werewolf|frankenstein|creep|zombi', n)),
 ('Hayvanlar', lambda h, n: re.search(r'bat|cat|spider|crow|raven|owl|rat|snake', n)),
 ('Şekerler',  lambda h, n: re.search(r'candy|treat|cupcake|basket|cookie|sweet|cake|apple', n)),
 ('Süsler',    lambda h, n: re.search(r'wreath|candle|web|tombstone|grave|coffin|cross|moon|hand|eye', n)),
 ('Diğer',     lambda h, n: True),
]
tabs['xmas'] = themed([h for h in heads if T(h,'Christmas') and ok(h)], XMAS_CATS, 140)
tabs['halloween'] = themed([h for h in heads if T(h,'Halloween') and ok(h)], HALL_CATS, 140)

# ------------------------------------------------------------------ ÜLKE BAYRAKLARI
COUNTRIES = {
 'Afghanistan':'Afganistan','Albania':'Arnavutluk','Algeria':'Cezayir','Andorra':'Andorra','Angola':'Angola',
 'Antigua and Barbuda':'Antigua ve Barbuda','Argentina':'Arjantin','Armenia':'Ermenistan','Australia':'Avustralya',
 'Austria':'Avusturya','Azerbaijan':'Azerbaycan','Bahamas':'Bahamalar','Bahrain':'Bahreyn','Bangladesh':'Bangladeş',
 'Barbados':'Barbados','Belarus':'Belarus','Belgium':'Belçika','Belize':'Belize','Benin':'Benin','Bhutan':'Butan',
 'Bolivia':'Bolivya','Bosnia and Herzegovina':'Bosna-Hersek','Botswana':'Botsvana','Brazil':'Brezilya','Brunei':'Brunei',
 'Bulgaria':'Bulgaristan','Burkina Faso':'Burkina Faso','Burundi':'Burundi','Cape Verde':'Yeşil Burun','Cabo Verde':'Yeşil Burun',
 'Cambodia':'Kamboçya','Cameroon':'Kamerun','Canada':'Kanada','Central African Republic':'Orta Afrika Cumhuriyeti',
 'Chad':'Çad','Chile':'Şili','China':'Çin','Colombia':'Kolombiya','Comoros':'Komorlar','Republic of the Congo':'Kongo Cumhuriyeti',
 'Congo':'Kongo Cumhuriyeti','Democratic Republic of the Congo':'Kongo Demokratik Cumhuriyeti','Costa Rica':'Kosta Rika',
 'Croatia':'Hırvatistan','Cuba':'Küba','Cyprus':'Kıbrıs','Czechia':'Çekya','Czech Republic':'Çekya','Denmark':'Danimarka',
 'Djibouti':'Cibuti','Dominica':'Dominika','Dominican Republic':'Dominik Cumhuriyeti','Ecuador':'Ekvador','Egypt':'Mısır',
 'El Salvador':'El Salvador','Equatorial Guinea':'Ekvator Ginesi','Eritrea':'Eritre','Estonia':'Estonya','Eswatini':'Esvatini',
 'Swaziland':'Esvatini','Ethiopia':'Etiyopya','Fiji':'Fiji','Finland':'Finlandiya','France':'Fransa','Gabon':'Gabon',
 'Gambia':'Gambiya','Georgia':'Gürcistan','Germany':'Almanya','Ghana':'Gana','Greece':'Yunanistan','Grenada':'Grenada',
 'Guatemala':'Guatemala','Guinea':'Gine','Guinea-Bissau':'Gine-Bissau','Guinea Bissau':'Gine-Bissau','Guyana':'Guyana',
 'Haiti':'Haiti','Honduras':'Honduras','Hungary':'Macaristan','Iceland':'İzlanda','India':'Hindistan','Indonesia':'Endonezya',
 'Iran':'İran','Iraq':'Irak','Ireland':'İrlanda','Italy':'İtalya','Ivory Coast':'Fildişi Sahili',
 "Cote d'Ivoire":'Fildişi Sahili','Jamaica':'Jamaika','Japan':'Japonya','Jordan':'Ürdün','Kazakhstan':'Kazakistan',
 'Kenya':'Kenya','Kiribati':'Kiribati','Kosovo':'Kosova','Kuwait':'Kuveyt','Kyrgyzstan':'Kırgızistan','Laos':'Laos',
 'Latvia':'Letonya','Lebanon':'Lübnan','Lesotho':'Lesotho','Liberia':'Liberya','Libya':'Libya','Liechtenstein':'Lihtenştayn',
 'Lithuania':'Litvanya','Luxembourg':'Lüksemburg','Madagascar':'Madagaskar','Malawi':'Malavi','Malaysia':'Malezya',
 'Maldives':'Maldivler','Mali':'Mali','Malta':'Malta','Marshall Islands':'Marshall Adaları','Mauritania':'Moritanya',
 'Mauritius':'Mauritius','Mexico':'Meksika','Micronesia':'Mikronezya','Moldova':'Moldova','Monaco':'Monako',
 'Mongolia':'Moğolistan','Montenegro':'Karadağ','Morocco':'Fas','Mozambique':'Mozambik','Myanmar':'Myanmar','Burma':'Myanmar',
 'Namibia':'Namibya','Nauru':'Nauru','Nepal':'Nepal','Netherlands':'Hollanda','New Zealand':'Yeni Zelanda',
 'Nicaragua':'Nikaragua','Niger':'Nijer','Nigeria':'Nijerya','North Korea':'Kuzey Kore','North Macedonia':'Kuzey Makedonya',
 'Macedonia':'Kuzey Makedonya','Norway':'Norveç','Oman':'Umman','Pakistan':'Pakistan','Palau':'Palau','Palestine':'Filistin',
 'Panama':'Panama','Papua New Guinea':'Papua Yeni Gine','Paraguay':'Paraguay','Peru':'Peru','Philippines':'Filipinler',
 'Poland':'Polonya','Portugal':'Portekiz','Qatar':'Katar','Romania':'Romanya','Russia':'Rusya','Rwanda':'Ruanda',
 'Saint Kitts and Nevis':'Saint Kitts ve Nevis','Saint Lucia':'Saint Lucia',
 'Saint Vincent and the Grenadines':'Saint Vincent ve Grenadinler','Samoa':'Samoa','San Marino':'San Marino',
 'Sao Tome and Principe':'São Tomé ve Príncipe','Saudi Arabia':'Suudi Arabistan','Senegal':'Senegal','Serbia':'Sırbistan',
 'Seychelles':'Seyşeller','Sierra Leone':'Sierra Leone','Singapore':'Singapur','Slovakia':'Slovakya','Slovenia':'Slovenya',
 'Solomon Islands':'Solomon Adaları','Somalia':'Somali','South Africa':'Güney Afrika','South Korea':'Güney Kore',
 'South Sudan':'Güney Sudan','Spain':'İspanya','Sri Lanka':'Sri Lanka','Sudan':'Sudan','Suriname':'Surinam','Sweden':'İsveç',
 'Switzerland':'İsviçre','Syria':'Suriye','Taiwan':'Tayvan','Tajikistan':'Tacikistan','Tanzania':'Tanzanya',
 'Thailand':'Tayland','Timor-Leste':'Doğu Timor','East Timor':'Doğu Timor','Togo':'Togo','Tonga':'Tonga',
 'Trinidad and Tobago':'Trinidad ve Tobago','Tunisia':'Tunus','Turkey':'Türkiye','Turkiye':'Türkiye','Türkiye':'Türkiye',
 'Turkmenistan':'Türkmenistan','Tuvalu':'Tuvalu','Uganda':'Uganda','Ukraine':'Ukrayna',
 'United Arab Emirates':'Birleşik Arap Emirlikleri','United Kingdom':'Birleşik Krallık','Great Britain':'Birleşik Krallık',
 'United States':'Amerika Birleşik Devletleri','United States of America':'Amerika Birleşik Devletleri',
 'USA':'Amerika Birleşik Devletleri','Uruguay':'Uruguay','Uzbekistan':'Özbekistan','Vanuatu':'Vanuatu',
 'Vatican City':'Vatikan','Vatican':'Vatikan','Venezuela':'Venezuela','Vietnam':'Vietnam','Yemen':'Yemen',
 'Zambia':'Zambiya','Zimbabwe':'Zimbabve','Northern Cyprus':'Kuzey Kıbrıs','Turkish Republic of Northern Cyprus':'Kuzey Kıbrıs',
 'European Union':'Avrupa Birliği','England':'İngiltere','Scotland':'İskoçya','Wales':'Galler','Hong Kong':'Hong Kong',
 'Ottoman Empire':'Osmanlı İmparatorluğu','Greenland':'Grönland','Puerto Rico':'Porto Riko',
}
def norm(s):
    s = s.lower().replace('&', 'and')
    s = re.sub(r'\b(flag of|flag|the)\b', ' ', s)
    return re.sub(r'[^a-z0-9ü]+', '', s)
CMAP = {norm(k): v for k, v in COUNTRIES.items()}
FLAG_TAGS = ['Flags (America)','Flags (Europe',' Other)','Flags (Asia)','Flags (BeNeLux)','Flags (Africa)',
             'Flags (Oceania)','Flags (Historical)']
CONT = [('Avrupa', ['Flags (Europe', 'Flags (BeNeLux)']), ('Asya', ['Flags (Asia)']), ('Afrika', ['Flags (Africa)']),
        ('Amerika', ['Flags (America)']), ('Okyanusya', ['Flags (Oceania)']), ('Diğer', [' Other)', 'Flags (Historical)'])]
def cont_index(h):
    for i, (_, tags) in enumerate(CONT):
        if anytag(h, tags): return i
    return len(CONT)
fl = [h for h in heads if anytag(h, FLAG_TAGS) and not T(h,'Flags (Pride)')]
seen, rows, unmatched = set(), [], collections.Counter()
for h in sorted(fl, key=lambda h: (cont_index(h), h['hash'])):
    k = norm(h['name'])
    if k in CMAP:
        tr = CMAP[k]
        if tr in seen: continue
        seen.add(tr); rows.append((cont_index(h), tr, h))
    else:
        unmatched[h['name']] += 1
rows.sort(key=lambda r: (r[0], r[1]))
tabs['flags'] = [entry(tr, h) for _, tr, h in rows]

# ------------------------------------------------------------------ SADE RENKLER
def hue_key(h):
    m = re.search(r'#([0-9a-fA-F]{6})', h['name'])
    if not m: return (9, 0, 0, h['name'])
    r, g, b = (int(m.group(1)[i:i+2], 16)/255 for i in (0, 2, 4))
    hh, ll, ss = colorsys.rgb_to_hls(r, g, b)
    if ss < 0.1: return (0, ll, 0, h['name'])       # griler önce
    return (1, round(hh, 2), ll, h['name'])
cb = [h for h in heads if T(h,'Colored Blocks') and ok(h)]
seen, out = set(), []
for h in sorted(cb, key=hue_key):
    if h['hash'] in seen: continue
    seen.add(h['hash']); out.append(entry(h['name'].strip(), h))
tabs['colors'] = out

# ------------------------------------------------------------------ TILSIMLAR (malzemeye göre, sonra harf sırası)
SGA_PREF = [('Oak Wood','Meşe'),('Cherry Plank','Kiraz Tahta'),('Mangrove Plank','Mangrov Tahta'),('Sculk Sensor','Sculk Sensörü'),
            ('Redstone Block','Kızıltaş Bloğu'),('Watermelon','Karpuz'),('Pumpkin','Balkabağı'),('Geode','Geod'),('Dirt','Toprak'),
            ('Stone','Taş'),('Standard Galactic','Düz')]
def sga_parts(n):
    m = re.search(r'Standard Galactic(?: Alphabet)? (\w)$', n)
    if not m: return None
    for i, (en, tr) in enumerate(SGA_PREF):
        if n.startswith(en): return i, tr, m.group(1)
    return len(SGA_PREF), '', m.group(1)
sga = []
for h in heads:
    if T(h,'Alphabet (Standard Galactic)'):
        p = sga_parts(h['name'].strip())
        if p: sga.append((p, h))
sga.sort(key=lambda x: (x[0][0], x[0][2], x[1]['hash']))
out = [entry(f"Büyü Masası Dili {p[2]}" + (f" ({p[1]})" if p[1] else ''), h) for p, h in sga]
runes = [h for h in heads if T(h,'Rune') and not anytag(h, ['Hypixel','Hypixel (Runes)']) and ok(h)]
out += [entry(h['name'].strip(), h) for h in pick(runes, per_name=4, cap=500)]
tabs['charms'] = out

# ------------------------------------------------------------------ SEMBOLLER (tür -> yön -> malzeme)
MAT_ORDER = {m: i for i, m in enumerate(MATERIAL_TR)}
DIRS = ['Arrow Up','Arrow Down','Arrow Left','Arrow Right','Arrow Left Up','Arrow Right Up','Arrow Left Down','Arrow Right Down','Arrow']
def mat_idx(name): return MAT_ORDER.get(split_material(name)[0], 999)
arrows = [h for h in heads if C(h,'alphabet') and anytag(h, ['Arrow','Arrow 2']) and ok(h)]
def arrow_key(h):
    n = h['name'].strip(); rest = split_material(n)[1]
    return (DIRS.index(rest) if rest in DIRS else len(DIRS), rest, mat_idx(n), n)
SYM_ORDER = ['Plus','Minus','Equals','Percent','Percent Sign','Degree','Checkmark','Heart','Star','Note','Pause','Refresh']
sym_words = set(SYM_ORDER)
math = [h for h in heads if C(h,'alphabet') and anytag(h, ['Mathematical Symbol','Gender Symbol','Money']) and ok(h)
        and split_material(h['name'].strip())[1] in sym_words]
def math_key(h):
    n = h['name'].strip(); rest = split_material(n)[1]
    return (SYM_ORDER.index(rest), mat_idx(n), n)
icons = [h for h in heads if anytag(h, ['Icons (Ironblock)','Icons (Other)','Icons (GUI)','Icons (white background)']) and ok(h)]
traffic = [h for h in heads if T(h,'Traffic Sign') and ok(h)]
def conv(hs, per_name, cap, key, tr=False):
    return [entry(tr_symbol_name(h['name'].strip()) if tr else h['name'].strip(), h)
            for h in pick(hs, per_name=per_name, cap=cap, key=key)]
tabs['symbols'] = (conv(arrows, 1, 700, arrow_key, True) + conv(math, 1, 300, math_key, True)
                   + conv(icons, 2, 500, lambda h: (h['name'].lower(), h['hash'])) + conv(traffic, 2, 300, lambda h: (h['name'].lower(), h['hash'])))

# ------------------------------------------------------------------ BAYRAKLAR 2 (sancak deseniyle, kendi tasarımım)
# Her kayıt: (ad, taban rengi, [(desen, renk), ...]). Desenler oyundaki sancak desenleridir.
# Not: yatay üçlü bantlarda dış bantlar sancak desenlerinin kalınlığı kadardır (yaklaşık).
def V3(a, b, c): return (b, [('stripe_left', a), ('stripe_right', c)])
def H3(a, b, c): return (b, [('stripe_top', a), ('stripe_bottom', c)])
def H2(top, bottom): return (bottom, [('half_horizontal', top)])
def V2(left, right): return (right, [('half_vertical', left)])
FLAG_DEFS = [
 ('Fransa', *V3('blue', 'white', 'red')), ('İtalya', *V3('green', 'white', 'red')),
 ('İrlanda', *V3('green', 'white', 'orange')), ('Belçika', *V3('black', 'yellow', 'red')),
 ('Romanya', *V3('blue', 'yellow', 'red')), ('Mali', *V3('green', 'yellow', 'red')),
 ('Gine', *V3('red', 'yellow', 'green')), ('Peru', *V3('red', 'white', 'red')),
 ('Çad', *V3('blue', 'yellow', 'red')), ('Fildişi Sahili', *V3('orange', 'white', 'green')),
 ('Nijerya', *V3('green', 'white', 'green')), ('Kamerun', *V3('green', 'red', 'yellow')),
 ('Senegal', *V3('green', 'yellow', 'red')), ('Litvanya', *H3('yellow', 'green', 'red')),
 ('Polonya', *H2('white', 'red')), ('Endonezya', *H2('red', 'white')), ('Monako', *H2('red', 'white')),
 ('Ukrayna', *H2('blue', 'yellow')),
 ('Almanya', *H3('black', 'red', 'yellow')), ('Rusya', *H3('white', 'blue', 'red')),
 ('Hollanda', *H3('red', 'white', 'blue')), ('Macaristan', *H3('red', 'white', 'green')),
 ('Bulgaristan', *H3('white', 'green', 'red')), ('Estonya', *H3('blue', 'black', 'white')),
 ('Avusturya', *H3('red', 'white', 'red')), ('Lüksemburg', *H3('red', 'white', 'light_blue')),
 ('Yemen', *H3('red', 'white', 'black')), ('Gabon', *H3('green', 'yellow', 'blue')),
 ('Sierra Leone', *H3('green', 'white', 'blue')), ('Ermenistan', *H3('red', 'blue', 'orange')),
 ('Bolivya', *H3('red', 'yellow', 'green')), ('Arjantin', *H3('light_blue', 'white', 'light_blue')),
 ('Kolombiya', *H3('yellow', 'blue', 'red')), ('Polonya (ters)', *H2('red', 'white')),
 ('Nijer', 'white', [('stripe_top', 'orange'), ('stripe_bottom', 'green'), ('circle', 'orange')]),
 ('Japonya', 'white', [('circle', 'red')]),
 ('Bangladeş', 'green', [('circle', 'red')]),
 ('Palau', 'light_blue', [('circle', 'yellow')]),
 ('Laos', 'blue', [('stripe_top', 'red'), ('stripe_bottom', 'red'), ('circle', 'white')]),
 ('İngiltere', 'white', [('straight_cross', 'red')]),
 ('İsviçre', 'red', [('straight_cross', 'white'), ('border', 'red')]),
 ('Madagaskar', 'green', [('half_horizontal', 'red'), ('stripe_left', 'white')]),
 ('Türkiye (sadeleştirilmiş)', 'red', [('circle', 'white'), ('half_vertical_right', 'red')]),
 ('Güney Kıbrıs', 'white', [('gradient_up', 'white')]),
]
# Emin olamadığım / tek başına tanınmayan kayıtlar çıkarılır
SKIP = {'Polonya (ters)', 'Güney Kıbrıs'}
flags2 = [{'n': n, 'b': b, 'l': [list(x) for x in l]} for n, b, l in FLAG_DEFS if n not in SKIP]

# ------------------------------------------------------------------ çıktı
data = {'colors': colors, 'glyphs': glyph_list, 'tabs': tabs, 'flags2': flags2}
os.makedirs(os.path.dirname(OUT), exist_ok=True)
json.dump(data, open(OUT, 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))

print('glyph:', len(glyph_list), '| sancak:', len(glyph_list) * len(colors))
for k, v in tabs.items():
    print(f"{k:12s} {len(v):5d}  örnek:", [e['n'] for e in v[:5]], '...', [e['n'] for e in v[-2:]])
print('bayrak2:', len(flags2))
print('toplam kafa:', sum(len(v) for v in tabs.values()))
print('eşleşmeyen bayrak örnekleri:', list(unmatched)[:25], len(unmatched))
print('KB:', os.path.getsize(OUT)//1024)
