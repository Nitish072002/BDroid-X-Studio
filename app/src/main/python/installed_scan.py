"""Compare a private snapshot of one current UnityFS target with staged mod assets.

The caller supplies a separate disposable directory for each candidate. Only these
copies may be renamed or merged. No game path or output bundle is accepted here.
"""
import gc
import json
import re
from pathlib import Path

from PIL import Image
from pc_skins import align_texture_pages, drop_duplicate_skeletons, page_pattern, page_index
from repacker import repacker as packing
from repacker.spine_skeleton import animation_ranges, apply_animation_choices, convert_skeleton_file


def _same_rig(source, live):
    if source == live:
        return True
    # A previous installation may have substituted individual animation timelines.
    # Accept only an exact reconstruction from variants in this very skeleton.
    try:
        base = animation_ranges(source)
        actual = animation_ranges(live)
    except (ValueError, IndexError, EOFError):
        return False
    if list(base) != list(actual):
        return False
    choices = {}
    for name, (start, end) in base.items():
        a, b = actual[name]
        if live[a:b] == source[start:end]:
            continue
        for option, (left, right) in base.items():
            if (re.fullmatch(re.escape(name) + r'_?[vV][0-9]{1,4}', option)
                    and source[left:right] == live[a:b]):
                choices[name] = option
                break
        else:
            return False
    return bool(choices) and apply_animation_choices(source, choices) == live


def _same_texture(path, texture):
    # Match the repacker's actual pixel format, even if the user's current switch changed.
    mode = int(texture.m_TextureFormat)
    if mode not in (4, 48) or texture.m_MipCount != 1:
        return False
    if getattr(getattr(texture, 'm_StreamData', None), 'size', 0):
        return False
    data = texture.image_data
    if not data:
        return False
    with Image.open(path) as source:
        if source.size != (texture.m_Width, texture.m_Height) or source.format != 'PNG':
            return False
        if mode == 4:
            # Compare vertically flipped rows in strips. No second full-size flipped image.
            if len(data) != source.width * source.height * 4:
                return False
            offset = 0
            for y in range(source.height, 0, -64):
                with source.crop((0, max(0, y - 64), source.width, y)) as strip:
                    pixels = strip.convert('RGBA').transpose(Image.FLIP_TOP_BOTTOM).tobytes()
                if data[offset:offset + len(pixels)] != pixels:
                    return False
                offset += len(pixels)
            return True
    encoded = packing._compress_texture_worker((str(path), path.stem.lower(), 4, 4))
    if not encoded['success']:
        raise ValueError('ASTC encoder unavailable')
    return encoded['compressed_data'] == data


def _prepared(folder, pc, textures):
    # Mirror the existing repacker's page alignment, surplus-page merger and
    # .json/.skel duplicate handling on disposable source copies only.
    index = packing._build_file_index(folder)
    for base, (_, _, directory) in index['skel_json'].items():
        pattern = page_pattern(base)
        names = sorted((name for name in textures if pattern.match(name)),
                       key=lambda x: page_index(x, base))
        if pc:
            align_texture_pages(directory, base, names)
        pages = [p for p in Path(directory).iterdir() if p.is_file() and
                 p.suffix.lower() == '.png' and pattern.match(p.stem)]
        if names and len(pages) > len(names):
            issue = packing._merge_spine_assets(directory, base, len(names), lambda *_: None,
                                                target_texture_names=names)
            if issue:
                raise ValueError('Cannot verify merged pages')
    return packing.drop_duplicate_skeletons(packing._build_file_index(folder)['all_files'],
                                           convert_skeleton_file, lambda *_: None)


def _match(folder, pc, assets, textures):
    items = _prepared(folder, pc, textures)
    keys = set()
    # Compare cheap text before decoding a potentially large texture.
    for path in sorted(map(Path, items), key=lambda p: p.suffix.lower() == '.png'):
        name = path.name.lower()
        image = name.endswith('.png')
        kind = 'Texture2D' if image else 'TextAsset'
        if image:
            name = name[:-4]
        elif name.endswith('.json'):
            name = name[:-5] + '.skel'
        elif name.endswith(('.txt', '.bytes')) and (kind, name) not in assets:
            name = name.rsplit('.', 1)[0]
        key = (kind, name)
        if key in keys or key not in assets:
            return set()
        keys.add(key)
        if not image:
            skeleton = name.endswith('.skel')
            expected = convert_skeleton_file(str(path), [])[0] if skeleton else path.read_bytes()
        for obj in assets[key]:
            if image:
                if not _same_texture(path, obj.read()):
                    return set()
            else:
                raw = obj.read().m_Script.encode('utf8', 'surrogateescape')
                if not (_same_rig(expected, raw) if skeleton else expected == raw):
                    return set()
    return keys


def _inspect(bundle, candidates):
    with open(bundle, 'rb') as stream:
        if stream.read(8) != b'UnityFS\0':
            raise ValueError('Expected a UnityFS game file')
    env = packing.UnityPy.load(bundle)
    if not env.objects:
        raise ValueError('No readable Unity objects')
    objmap = {True: {}, False: {}}
    textures = {}
    for obj in env.objects:
        kind = obj.type.name
        if kind not in ('Texture2D', 'TextAsset'):
            continue
        original = obj.peek_name() or obj.read().m_Name
        if not original:
            continue
        key = original.lower()
        if kind == 'Texture2D':
            textures.setdefault(key, original)
        objmap[False].setdefault((kind, key), []).append(obj)
        if kind == 'TextAsset' and key.endswith(('.skel.bytes', '.skel.txt', '.atlas.txt')):
            key = key.rsplit('.', 1)[0]
        objmap[True].setdefault((kind, key), []).append(obj)

    matches = {}
    for i, candidate in enumerate(candidates):
        pc = candidate['pc']
        keys = _match(candidate['directory'], pc, objmap[pc], textures.values())
        if keys:
            # Detect overlapping aliases even when PC/Android asset names differ.
            matches[i] = {id(obj) for key in keys for obj in objmap[pc][key]}
    ambiguous = {i for i, keys in matches.items()
                 if any(i != j and keys & other for j, other in matches.items())}
    return {'matched': [i for i in matches if i not in ambiguous],
            'ambiguous': bool(ambiguous)}


def inspect_bundle(bundle, candidates_json):
    try:
        return json.dumps(_inspect(bundle, json.loads(candidates_json)))
    finally:
        gc.collect()
