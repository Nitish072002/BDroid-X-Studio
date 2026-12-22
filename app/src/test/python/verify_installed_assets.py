"""Exercise legacy discovery against synthetic UnityFS bundles and an optional local mod folder."""
import hashlib
import json
import shutil
from types import SimpleNamespace
from unittest.mock import patch
import sys
from pathlib import Path
from tempfile import TemporaryDirectory

from verify_pc_bundle import fixture, repacker, Image, write_skel_42
import installed_scan


def match(bundle, *folders, pc=True):
    jobs = [{'directory': str(d), 'pc': pc} for d in folders]
    return json.loads(installed_scan.inspect_bundle(str(bundle), json.dumps(jobs)))


def pack(bundle, stage, output, choices=None, pc=True):
    ok, detail, unmatched = repacker.repack_bundle(str(bundle), str(stage), str(output), False,
                                                   pc_skin=pc, animation_choices=choices)
    assert ok and not unmatched, detail


def example(root):
    folder = root/'mod'
    folder.mkdir()
    base = 'char001206'
    rig = {'skeleton': {'spine': '4.2.43'}, 'bones': [{'name': 'root'}],
           'slots': [], 'skins': [], 'animations': {}}
    (folder/(base + '.skel')).write_bytes(write_skel_42(rig))
    (folder/(base + '.atlas')).write_text(base + '.png\nsize: 10,86\nfilter: Linear,Linear\nregion\nbounds: 0,0,10,86\n')
    png = folder/(base + '.png')
    im = Image.new('RGBA', (10, 86), (12, 44, 156, 255))
    im.putpixel((0, 0), (41, 23, 4, 19))
    im.save(png)
    source = root/'original'
    # Check the ASTC comparison path with deterministic encoder output on the host.
    texture = SimpleNamespace(m_TextureFormat=48, m_Width=10, m_Height=86, m_MipCount=1,
                              image_data=b'compressed')
    with patch.object(repacker, '_compress_texture_worker',
                      return_value={'success': True, 'compressed_data': b'compressed'}):
        assert installed_scan._same_texture(png, texture)
        texture.image_data = b'other'
        assert not installed_scan._same_texture(png, texture)
    source.write_bytes(fixture([base]))
    game = root/'live/__data'
    pack(source, folder, game)
    initial = game.read_bytes()
    assert match(game, folder) == {'matched': [0], 'ambiguous': False}
    assert match(game, folder, pc=False)['matched'] == [0]
    other = root/'other'
    shutil.copytree(folder, other)
    assert match(game, folder, other) == {'matched': [], 'ambiguous': True}
    im.putpixel((5, 76), (11, 12, 13, 18))
    im.save(other/png.name)
    assert match(game, other, folder)['matched'] == [1]
    assert not match(game, other)['matched']
    assert not match(source, folder)['matched']
    assert not match(game, root/'empty')['matched']
    png_only = root/'textures'
    png_only.mkdir()
    shutil.copy2(png, png_only/png.name)
    assert match(game, png_only)['matched'] == [0]
    assert game.read_bytes() == initial
    source.write_bytes(fixture([base + '_1'], suffix='.bytes'))
    stage = root/'pc'
    shutil.copytree(folder, stage)
    pack(source, stage, game)
    assert match(game, folder)['matched'] == [0]
    print('Discovery verified for current, original, wrong texture, duplicate, PC remap and PNG-only targets')


def variant(root, folder):
    skel, = folder.glob('*.skel')
    base = skel.stem
    stage = root/'asset'
    stage.mkdir()
    for ext in ('.png', '.atlas', '.skel'):
        shutil.copy2(folder/(base+ext), stage)
    source = root/'original'
    source.write_bytes(fixture([base], base, '.bytes'))
    game = root/'live/__data'
    for key in ('A_cut_v2', 'A_cut_v3'):
        choice = {skel.name: {'sha256': hashlib.sha256(skel.read_bytes()).hexdigest(),
                              'tracks': {'A_cut': key}}}
        pack(source, stage, game, choice)
        digest = hashlib.sha256(game.read_bytes()).digest()
        assert match(game, stage)['matched'] == [0]
        assert digest == hashlib.sha256(game.read_bytes()).digest()
        print('Detected existing variant without saved choices', key)


if __name__ == '__main__':
    with TemporaryDirectory() as td:
        example(Path(td))
    if len(sys.argv) > 1:
        with TemporaryDirectory() as td:
            variant(Path(td), Path(sys.argv[1]))
