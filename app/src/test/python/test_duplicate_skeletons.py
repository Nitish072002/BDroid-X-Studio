"""PC packs that ship a rig as both .json and .skel."""
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'main/python'))
import pc_skins
import resolver

ID = 'cutscene_char003501'
INDEX = {'exact': {ID: {'cut': 12}}, 'bundles': {}}


class DuplicateSkeletonTest(unittest.TestCase):
    def test_scan_accepts_json_plus_skel(self):
        files = [ID + ext for ext in ('.modfile', '.atlas', '.json', '.skel', '.png', '_2.png')]
        result = resolver.resolve_mod_folder(files, INDEX)
        self.assertEqual(result['resolutionState'], 'KNOWN')
        self.assertEqual(result['pcFiles'][ID + '.json'], ID + '.json')
        self.assertEqual(result['pcFiles'][ID + '.skel'], ID + '.skel.bytes')

    def choose(self, region, broken_convert=False):
        with tempfile.TemporaryDirectory() as d:
            paths = [str(Path(d, ID + ext)) for ext in ('.atlas', '.json', '.skel.bytes')]
            Path(paths[0]).write_text('a.png\nsize: 1,1\narm\nbounds: 0,0,1,1\n')
            Path(paths[1]).write_text(json.dumps(
                {'skins': [{'attachments': {'s': {region: {}}}}]}))

            def convert(path):
                if broken_convert:
                    raise ValueError(path)

            kept = pc_skins.drop_duplicate_skeletons(paths, convert, lambda message: None)
            return [Path(p).name[len(ID):] for p in kept]

    def test_json_wins_like_on_pc(self):
        self.assertEqual(self.choose('arm'), ['.atlas', '.json'])

    def test_falls_back_when_json_does_not_match_atlas(self):
        self.assertEqual(self.choose('leg'), ['.atlas', '.skel.bytes'])

    def test_falls_back_when_json_cannot_convert(self):
        self.assertEqual(self.choose('arm', broken_convert=True), ['.atlas', '.skel.bytes'])


if __name__ == '__main__':
    unittest.main()
