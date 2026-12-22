"""Repack a supplied 4.2 cutscene folder using a temporary UnityFS Android target.

Run this separately from unittest. Supply a directory containing one named
.skel with a matching .atlas and .png, for example the cutscene_char068002 mod.
No game resources are bundled. No game connection, live cache or Shizuku required.
"""
import hashlib
import json
from pathlib import Path
import shutil
import sys
from tempfile import TemporaryDirectory

from verify_pc_bundle import fixture, repacker, resolve_mod_folder
from repacker.spine_skeleton import animation_ranges, read_skel_42
import main_script


def sha(data):
    return hashlib.sha256(data).hexdigest()


def compare(source, output, choices):
    before, after = animation_ranges(source), animation_ranges(output)
    assert list(before) == list(after)
    original = read_skel_42(source)
    actual = read_skel_42(output)
    original_tracks = original.pop('animations')
    actual_tracks = actual.pop('animations')
    assert original == actual
    for name, (a, b) in after.items():
        expected = choices.get(name, name)
        x, y = before[expected]
        assert source[x:y] == output[a:b], name
        assert original_tracks[expected] == actual_tracks[name], name
    if not choices:
        assert output == source
    print('Verified', choices or 'default', len(after), 'animation blocks and rig')


def exercise(folder):
    skel, = folder.glob('*.skel')
    name = skel.stem
    files = [skel, skel.with_suffix('.atlas'), skel.with_suffix('.png')]
    checks = {f: sha(f.read_bytes()) for f in files}
    raw = skel.read_bytes()
    index = {'exact': {name: {'cut': 12}}, 'bundles': {}}
    plan = resolve_mod_folder([p.name for p in files] + [name + '.modfile'], index)
    assert plan['resolutionState'] == 'KNOWN'
    assert set(plan['pcFiles']) == {p.name for p in files}
    with TemporaryDirectory() as td:
        root = Path(td)
        stage = root/'stage'
        stage.mkdir()
        for path, target in plan['pcFiles'].items():
            shutil.copyfile(folder/path, stage/target)
        textures = set()
        for i, choices in enumerate([{}, {'A_cut':'A_cut_v2'}, {'A_cut':'A_cut_v3'},
                                      {'A_cut':'A_cut_v3', 'B_cut':'B_cut_v2'}]):
            source, out = root/'__data', root/str(i)/'__data'
            suffix = '.bytes' if i % 2 else ''
            original = fixture([name], name, suffix)
            source.write_bytes(original)
            settings = {name+'.skel': {'asset':name+'.skel', 'sha256':checks[skel], 'tracks':choices}} if choices else {}
            ok, message, unmatched = main_script.main(
                str(source), str(stage), str(out), False, None, True, json.dumps(settings))
            assert ok and json.loads(unmatched) == [], (message, unmatched)
            assert source.read_bytes() == original
            env = repacker.UnityPy.load(str(out))
            objects = {item.peek_name():item.read() for item in env.objects}
            assert objects['unrelated'].m_Script == 'untouched'
            atlas = objects[name+'.atlas'+('.txt' if suffix else '')]
            assert atlas.m_Script == files[1].read_text()
            textures.add(sha(bytes(objects[name].image_data)))
            result = objects[skel.name+suffix].m_Script.encode('utf-8', 'surrogateescape')
            compare(raw, result, choices)
            del env, objects
        assert len(textures) == 1
        for i, (asset, digest, tracks) in enumerate([
            ('absent.skel', checks[skel], {'A_cut':'A_cut_v2'}),
            (skel.name, '0'*64, {'A_cut':'A_cut_v2'}),
            (skel.name, checks[skel], {'A_cut':'A_cut_v4000'}),
        ]):
            dest = root/('bad-'+str(i))/'__data'
            settings = {asset: {'sha256':digest, 'tracks':tracks}}
            ok, msg, unused = main_script.main(str(source), str(stage), str(dest), False, None, True, json.dumps(settings))
            assert not ok and not dest.exists() and 'animation' in msg.lower(), msg
        assert all(sha(f.read_bytes()) == digest for f, digest in checks.items())
        print('4 animation exports and 3 no-write checks passed for', name)


if __name__ == '__main__':
    exercise(Path(sys.argv[1]))
