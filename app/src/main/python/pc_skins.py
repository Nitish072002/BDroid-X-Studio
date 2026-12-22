"""Map loose PC skin assets to individual Android catalog targets.

The PC manager uses a .modfile's basename, not executable loader code. The
planner returns a whitelist of source paths and names for each selectable
skin. Original files, marker contents and foreign bundle paths are never used
as Android destinations.
"""
import json
import os
import re
from collections import defaultdict
from catalog_index import asset_stem, variant_stem

_ID = re.compile(r'(?:cutscene_char_?\d{6}|char_?\d{6}|npc_?\d+|illust_(?:dating|talk|special)_?\d+|specialillust\d+|storypack\d+_\d+|rhythmhitanim)(?:_\d+)?$', re.I)
_SKELS = ('.skel.bytes', '.skel.txt', '.skel', '.json')
_ATLASES = ('.atlas.txt', '.atlas')
_TYPES = _SKELS + _ATLASES + ('.png',)
# Spine names extra atlas pages name2.png, name3.png... or name_2.png.
_PAGE_SUFFIX = r'(?:_\d+|[2-9]|[1-9]\d+)'


def page_pattern(base):
    """Match an atlas page belonging to base, including the first page."""
    return re.compile(re.escape(base) + _PAGE_SUFFIX + r'?$', re.I)


def page_index(stem, base):
    """Numeric page order, so page 10 sorts after page 9."""
    tail = stem[len(base):].lstrip('_')
    return int(tail) if tail.isdigit() else 1


def _folder(path):
    return re.sub(r'(?:^|/)(?:textures|images)$', '', path.rpartition('/')[0].lower())


def _find_pages(paths, resolve):
    """Map numbered PNG pages to the skin that owns them.

    A page is not a skin: illust_dating207.png is page 7 of illust_dating20.
    """
    def stem(path):
        return asset_stem(path.rsplit('/', 1)[-1])

    rigs = [p for p in paths if p.lower().endswith(_SKELS + _ATLASES)]
    own = {(_folder(p), stem(p)) for p in rigs}
    atlases = [(_folder(p), stem(p)) for p in paths if p.lower().endswith(_ATLASES)]
    atlases.sort(key=lambda a: -len(a[1]))

    owners = {}
    for path in paths:
        if not path.lower().endswith('.png'):
            continue
        folder, name = _folder(path), stem(path)
        if (folder, name) in own:
            continue
        base = next((b for d, b in atlases
                     if d == folder and b != name and _ID.fullmatch(b)
                     and page_pattern(b).match(name)), None)
        # Texture-only mods ship pages without an atlas. Look for a known
        # skeleton only when the page name has no Android target itself.
        if base is None and _ID.fullmatch(name) and not resolve([name + '.png']).get('targetHash'):
            for cut in range(len(name) - 1, 0, -1):
                parent = name[:cut]
                if (_ID.fullmatch(parent) and page_pattern(parent).match(name)
                        and resolve([parent + '.skel']).get('targetHash')):
                    base = parent
                    break
        if base:
            owners[path] = base
    return owners


def _family(base):
    key = asset_stem(base)
    if key.startswith(('char', 'cutscene_char', 'npc')):
        key = re.sub(r'^(cutscene_char|char|npc)_(?=\d)', r'\1', key)
        return variant_stem(key)
    return key


def _invalid(reason, names):
    return dict(resolutionState='INVALID', errorReason=reason, targetHash=None,
                candidateHashes=[], resolvedTargets=[], resolvedFamilyKey=None,
                unresolvedFiles=[f.rsplit('/', 1)[-1] for f in names[:8]])


def _piece(base, files, resolve):
    """Normalize a coherent skeleton, atlas and its PNG pages in staging only."""
    skels = [p for p in files if p.lower().endswith(_SKELS)]
    atlases = [p for p in files if p.lower().endswith(_ATLASES)]
    pages = [p for p in files if p.lower().endswith('.png')]
    # PC packs often ship one rig as both JSON and binary. BrownDustX loads the
    # JSON, so keep the binary only as a fallback (.skel.bytes hides it from preview).
    backup = None
    if len(skels) == 2:
        first, second = sorted(skels, key=lambda p: not p.lower().endswith('.json'))
        if (first.lower().endswith('.json') and not second.lower().endswith('.json')
                and asset_stem(first.rsplit('/', 1)[-1]) == asset_stem(second.rsplit('/', 1)[-1])):
            skels, backup = [first], second
    if len(skels) > 1 or len(atlases) > 1:
        return _invalid("More than one skeleton or atlas for this skin. Separate the variants.", files)
    if len({p.rsplit('/', 1)[-1].lower() for p in pages}) != len(pages):
        return _invalid("Duplicate texture names. Separate the PC variants into folders.", files)
    if skels and (not atlases or not pages):
        return _invalid("This PC skeleton needs a matching atlas and its PNG pages.", files)
    if not base or not re.fullmatch(r'[a-z0-9_][a-z0-9_.-]{0,174}', base):
        return _invalid("The PC skin needs a recognized asset ID.", files)
    mapped = {}
    if skels:
        mapped[skels[0]] = base + ('.json' if skels[0].lower().endswith('.json') else '.skel')
    if backup:
        mapped[backup] = base + '.skel.bytes'
    if atlases:
        mapped[atlases[0]] = base + '.atlas'
    # Keep page numbers when possible. A later pass matches the names in the
    # actual Android Texture2D table before any data gets committed.
    occupied = set()
    for i, page in enumerate(sorted(pages)):
        original = asset_stem(page.rsplit('/', 1)[-1])
        name = original if page_pattern(base).match(original) else base
        if len(pages) > 1 and name in occupied:
            name = base + '_' + str(i)
            while name in occupied:
                name += '0'
        occupied.add(name)
        mapped[page] = name + '.png'
    result = resolve(list(mapped.values()))
    if not skels and not atlases and not result.get('targetHash'):
        # Page names are not catalog keys. Their skeleton's bundle holds them.
        parent = resolve([base + '.skel'])
        if parent.get('targetHash'):
            result = parent
    if result.get('targetHash'):
        pages_of_base = {n.lower() for n in mapped.values() if n.endswith('.png')}
        result['unresolvedFiles'] = [n for n in result.get('unresolvedFiles') or []
                                     if n not in pages_of_base]
    result['pcFiles'] = mapped
    result['resolvedFamilyKey'] = base
    return result


def resolve_package(names, index, hints, resolve_single, ignore):
    """One scan result per independent skin, even in a shared PC ZIP."""
    def resolve(items):
        return resolve_single(items, index, hints)

    paths = []
    markers = defaultdict(list)
    for raw in names or ():
        path = raw.replace('\\', '/')
        directory, _, filename = path.rpartition('/')
        if not filename or any(c in ('', '.', '..') for c in path.split('/')) or ':' in path or '\x00' in path:
            return _invalid("Unsafe archive path. Rebuild the ZIP with relative paths.", [path])
        if any(c.lower() in ('__macosx', '.old', '.git') for c in directory.split('/')):
            continue
        lower = filename.lower()
        if lower.endswith('.modfile') and _ID.fullmatch(lower[:-8]):
            markers[directory.lower()].append(_family(lower))
        if not ignore(path) and lower.endswith(_TYPES):
            paths.append(path)

    original = resolve(names)
    multi = original.get('errorReason') == 'Mod files map to different bundles'
    nested = any('/textures/' in '/' + p.lower() for p in paths)
    # Retain ordinary Android resolution for existing single-bundle mods.
    owners = _find_pages(paths, resolve)
    orphaned = bool(owners) and not original.get('targetHash')
    if not paths or not (markers or multi or nested or orphaned):
        if owners and original.get('targetHash'):
            paged = {p.rsplit('/', 1)[-1].lower() for p in owners}
            original['unresolvedFiles'] = [n for n in original['unresolvedFiles'] if n not in paged]
        return original
    if len(set(paths)) != len(paths):
        return _invalid("Duplicate paths in this archive. Separate the PC variants.", paths)

    roots = sorted(markers, key=len, reverse=True)
    groups = defaultdict(list)
    for path in paths:
        folder = path.rpartition('/')[0].lower()
        match = next((r for r in roots if not r or folder == r or folder.startswith(r + '/')), None)
        if match is None:
            match = re.sub(r'(?:^|/)(?:textures|images)$', '', folder)
        groups[match].append(path)

    parts = []
    for root, files in groups.items():
        declared = list(dict.fromkeys(markers.get(root, [])))
        # Group by concrete actor first. Char, cutscene_char and scene assets
        # must not compete for a single bundle based on a majority of files.
        actor_files = defaultdict(list)
        extras = []
        for p in files:
            filename = p.rsplit('/', 1)[-1]
            if p in owners:
                actor_files[_family(owners[p] + '.png')].append(p)
            elif _ID.fullmatch(asset_stem(filename)):
                actor_files[_family(filename)].append(p)
            else:
                extras.append(p)
        # A single marker on a complete donor rig indicates a PC costume swap.
        # Route it to the declared recipient only, never to the donor as well.
        if len(declared) == 1 and len(actor_files) == 1 and declared[0] not in actor_files:
            donor = next(iter(actor_files))
            donor_files = actor_files[donor]
            if (any(p.lower().endswith(_SKELS) for p in donor_files)
                    and any(p.lower().endswith(_ATLASES) for p in donor_files)):
                actor_files[declared[0]] = actor_files.pop(donor)
        for key in declared:
            actor_files.setdefault(key, [])
        if len(actor_files) == 1:
            key = next(iter(actor_files))
            group = actor_files[key]
            # Unnamed Spine pages or skeletons can use a unique PC marker.
            # Independent, catalog-backed assets remain separately selectable.
            deferred = []
            for p in extras:
                fn = p.rsplit('/', 1)[-1]
                stem = asset_stem(fn)
                same_stem = any(stem == asset_stem(x.rsplit('/', 1)[-1]) for x in group)
                extra_json = fn.lower().endswith('.json') and any(
                    q.lower().endswith(('.skel', '.skel.bytes', '.skel.txt')) for q in group + extras)
                if extra_json or (not same_stem and resolve([fn]).get('targetHash')):
                    deferred.append(p)
                else:
                    group.append(p)
            extras = deferred
        for key, group in actor_files.items():
            if group:
                parts.append(_piece(key, group, resolve))
        if extras:
            # Other catalog-backed resources, e.g. flat artwork in Textures/.
            buckets = defaultdict(list)
            for p in extras:
                fn = p.rsplit('/', 1)[-1]
                target = resolve([fn]).get('targetHash')
                buckets[target].append(p)
            for target, group in buckets.items():
                isolated = resolve(group)
                if not target:
                    parts.append(_invalid("No Android target for these PC assets.", group))
                    continue
                mapped = {p: p.rsplit('/', 1)[-1] for p in group}
                if len({f.lower() for f in mapped.values()}) != len(group):
                    parts.append(_invalid("Duplicate PC assets. Separate the variants.", group))
                    continue
                isolated['pcFiles'] = mapped
                parts.append(isolated)
    if not parts:
        return original
    if len(parts) == 1:
        return parts[0]
    # Give each part a stable identity independent of filesystem order.
    nominated = {name for group in markers.values() for name in group}
    parts.sort(key=lambda p: (p.get('resolutionState') != 'KNOWN',
                              p.get('resolvedFamilyKey') not in nominated,
                              p.get('resolvedFamilyKey') or '', sorted(p.get('pcFiles') or {})))
    return dict(parts[0], parts=parts)



def align_texture_pages(directory, base, texture_names):
    """Align a PC atlas to this candidate's Android texture slots in scratch."""
    from pathlib import Path
    root = Path(directory)
    pattern = page_pattern(base)
    slots = [t for t in texture_names if pattern.match(t)]
    pages = sorted((p for p in root.iterdir() if p.is_file() and p.suffix.lower() == '.png'
                    and pattern.match(p.stem)), key=lambda p: page_index(p.stem, base))
    atlas = next((p for p in root.iterdir() if p.name.lower() in
                  (base.lower() + '.atlas', base.lower() + '.atlas.txt')), None)
    if not atlas or not pages or not slots or len(pages) > len(slots):
        return False  # The existing atlas merger handles a surplus of pages.
    existing = {p.stem.lower() for p in pages}
    available = [name for name in slots if name.lower() not in existing]
    wanted = {name.lower() for name in slots}
    changed = {}
    for page in pages:
        if page.stem.lower() in wanted:
            continue
        name = available.pop(0) + '.png'
        if (root / name).exists():
            raise ValueError("Duplicate Android texture slot " + name)
        changed[page.name.lower()] = name
        page.rename(root / name)
    if not changed:
        return False
    lines = atlas.read_text(encoding='utf-8-sig').splitlines()
    matched = set()
    for i, line in enumerate(lines):
        key = line.strip().lower()
        if key not in changed:
            continue
        if not i or not lines[i - 1].strip() or (i + 1 < len(lines) and
                lines[i + 1].strip().startswith(('size:', 'format:', 'filter:', 'pma:'))):
            lines[i] = changed[key]
            matched.add(key)
    if set(changed) != matched:
        raise ValueError("A PC texture is absent from its atlas. Check the selected skin.")
    atlas.write_text('\n'.join(lines) + '\n', encoding='utf-8')
    return True


def _json_fits_atlas(json_path, atlas_path):
    """False when the JSON draws a region that the atlas does not contain."""
    with open(atlas_path, encoding='utf-8-sig') as handle:
        regions = {line.strip() for line in handle if ':' not in line}
    with open(json_path, encoding='utf-8-sig') as handle:
        skins = json.load(handle).get('skins') or []
    if isinstance(skins, dict):
        slot_maps = list(skins.values())
    else:
        slot_maps = [skin.get('attachments') or {} for skin in skins]
    for slots in slot_maps:
        for attachments in slots.values():
            for key, item in attachments.items():
                if item.get('type', 'region') not in ('region', 'mesh', 'linkedmesh') or 'sequence' in item:
                    continue
                if (item.get('path') or item.get('name') or key).strip() not in regions:
                    return False
    return True


def drop_duplicate_skeletons(paths, convert, report):
    """Where a rig has JSON and binary skeletons, keep the one that will work."""
    rigs = defaultdict(list)
    for path in paths:
        lower = path.lower()
        if lower.endswith(_SKELS):
            rigs[(os.path.dirname(path), asset_stem(os.path.basename(lower)))].append(path)
    dropped = set()
    for (folder, stem), skels in rigs.items():
        jsons = [p for p in skels if p.lower().endswith('.json')]
        binaries = [p for p in skels if p not in jsons]
        if len(jsons) != 1 or not binaries:
            continue
        atlas = next((p for p in paths if os.path.dirname(p) == folder
                      and p.lower().endswith(_ATLASES)
                      and asset_stem(os.path.basename(p)) == stem), None)
        try:
            usable = atlas is None or _json_fits_atlas(jsons[0], atlas)
            if usable:
                convert(jsons[0])
        except Exception:
            usable = False
        if usable:
            dropped.update(binaries)
        else:
            report('The .json for %s does not work with this mod. Using the .skel.' % stem)
            dropped.update(jsons)
    return [p for p in paths if p not in dropped]
