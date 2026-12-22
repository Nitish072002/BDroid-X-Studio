"""Synthetic inputs only. The JSON fixture is also consumed by Android PcSkinTest."""
import json
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT.parent / 'main/python'))
import resolver


class PcSkinsTest(unittest.TestCase):
    def setUp(self):
        self.fixture = json.loads((ROOT/'resources/pc-liatris.json').read_text())
        self.index = self.fixture['index']
        self.trio = ['char001206.' + suffix for suffix in ('atlas', 'png', 'skel')]
        self.cut = ['cutscene_' + name for name in self.trio]

    def scan(self, files):
        return resolver.resolve_mod_folder(files, self.index)

    def test_scanner_returns_same_routes_used_on_android(self):
        self.assertEqual(self.scan(self.fixture['files']), self.fixture['result'])
        windows = [name.replace('/', '\\') for name in self.fixture['files']]
        self.assertEqual(self.scan(windows), self.fixture['result'])

    def test_previously_rejected_liatris_mixed_package(self):
        files = self.cut + self.trio
        before = resolver._resolve_single(files, self.index)
        self.assertEqual(before['errorReason'], 'Mod files map to different bundles')
        self.assertEqual(set(before['unresolvedFiles']), set(self.trio))
        parts = self.scan(files)['parts']
        self.assertEqual([p['targetHash'] for p in parts], ['standing','cut'])
        self.assertEqual(set(parts[0]['pcFiles']), set(self.trio))
        self.assertEqual(set(parts[1]['pcFiles']), set(self.cut))

    def test_marker_drives_donor_skin_without_targeting_donor(self):
        self.index['exact']['char000111'] = {'donor': 8}
        files = ['char001206.modfile'] + [f.replace('001206','000111') for f in self.trio]
        skin = self.scan(files)
        self.assertEqual(skin['targetHash'], 'standing')
        self.assertEqual(set(skin['pcFiles'].values()),set(self.trio))
        self.assertNotIn('donor',skin['candidateHashes'])

    def test_marker_can_name_a_generic_skin(self):
        skin = self.scan(['s/CHAR001206.MODFILE', 's/Body.skel.bytes', 's/Body.atlas.txt',
                          's/Textures/body.png', 's/preview.png', 's/intro.modfile', 's/loader.dll'])
        self.assertEqual(skin['targetHash'], 'standing')
        self.assertEqual(set(skin['pcFiles'].values()),set(self.trio))
        self.assertEqual(len(skin['pcFiles']),3)

    def test_extra_resource_does_not_hide_standing_trio(self):
        self.index['exact']['poster'] = {'poster_bundle':8}
        files = self.trio + ['Textures/poster.png','char001206.modfile']
        parts = self.scan(files)['parts']
        self.assertEqual(parts[0]['targetHash'],'standing')
        self.assertEqual(set(parts[0]['pcFiles']),set(self.trio))
        self.assertEqual(parts[1]['targetHash'],'poster_bundle')

    def test_unknown_desktop_metadata_does_not_replace_a_skeleton(self):
        files = self.trio + ['char001206.modfile','unsupported.json']
        parts = self.scan(files)['parts']
        self.assertEqual(set(parts[0]['pcFiles']), set(self.trio))
        self.assertFalse(parts[1].get('targetHash'))

    def test_separate_variants_are_stable_and_isolated(self):
        files = [v+'/'+f for v in ['blue','red'] for f in self.trio+['char001206.modfile']]
        parts = self.scan(files)['parts']
        self.assertEqual(len(parts), 2)
        self.assertEqual([p['pcFiles'] for p in parts],
                         [p['pcFiles'] for p in self.scan(files[::-1])['parts']])
        self.assertTrue(all(f.startswith('blue/') for f in parts[0]['pcFiles']))
        self.assertTrue(all(f.startswith('red/') for f in parts[1]['pcFiles']))

    def test_non_asset_files_and_executables_alone_never_resolve(self):
        for files in [['loader.dll','plugin.exe','loader.ini','char001206.exe'],['char001206.modfile'],['thumbnail.png']]:
            self.assertFalse(self.scan(files).get('targetHash'))

    def test_missing_skeleton_companions_unsafe_path_or_duplicate(self):
        for paths in [self.trio[:-1]+['../bad.png'], self.trio+self.trio, ['char001206.skel'],
                      ['char001206.skel', 'char001206.atlas'], ['char001206.skel','char001206.png']]:
            result = self.scan(paths+['char001206.modfile'])
            self.assertEqual(result['resolutionState'],'INVALID')
            self.assertFalse(result['targetHash'])

    def test_ordinary_android_and_hint_resolution_still_work(self):
        self.assertEqual(self.scan(self.trio),resolver._resolve_single(self.trio,self.index))
        self.assertEqual(resolver.resolve_mod_folder(['special.png'],self.index,
                                                    {'special':'standing'})['targetHash'],'standing')

