"""Synthetic rigs exercise selection without any game or mod files."""
import hashlib
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'main/python'))
from repacker.spine_skeleton import (
    SpineFormatError, animation_ranges, apply_animation_choices,
    convert_skeleton_file, read_skel_42, selected_skeleton, write_skel_42,
)


def rig():
    # A bone named like an animation catches accidental string replacements.
    animations = {}
    for i, name in enumerate(('A_cut', 'A_cut_v2', 'A_cut_v3', 'bulb', 'B_cut',
                              'B_cut_v2', 'loop_2', 'loop_2_v3', '演出', '演出V2')):
        frames = [{'time': j * 0.1, 'value': 10.0 * i + j} for j in range(i + 1)]
        animations[name] = {'bones': {'A_cut': {'rotate': frames}}}
    return {'skeleton': {'spine': '4.2.43'}, 'bones': [{'name': 'A_cut'}],
            'slots': [], 'skins': [], 'animations': animations}


class AnimationChoiceTest(unittest.TestCase):
    def setUp(self):
        self.source = write_skel_42(rig())

    def check_tracks(self, source, choices):
        before = read_skel_42(source)
        output = apply_animation_choices(source, choices)
        after = read_skel_42(output)
        a, b = before.pop('animations'), after.pop('animations')
        self.assertEqual(before, after)
        self.assertEqual(list(a), list(b))
        for name in a:
            self.assertEqual(a[choices.get(name, name)], b[name], name)
        for name, target in choices.items():
            self.assertNotEqual(a[name], b[name])
            self.assertEqual(a[target], b[target])
        return output

    def test_select_v2_then_v3_and_reset(self):
        second = self.check_tracks(self.source, {'A_cut': 'A_cut_v2'})
        third = self.check_tracks(self.source, {'A_cut': 'A_cut_v3'})
        self.assertNotEqual(second, third)
        self.assertIs(self.source, apply_animation_choices(self.source, {}))

    def test_independent_multiple_choices_including_loops(self):
        self.check_tracks(self.source, {'A_cut': 'A_cut_v3', 'B_cut': 'B_cut_v2',
                                        'loop_2': 'loop_2_v3', '演出': '演出V2'})

    def test_invalid_pair_or_truncation_rejected(self):
        for base, track in [('A_cut','bulb'), ('A_cut','B_cut_v2'), ('A_cut','A_cut_v4'),
                            ('absent','A_cut_v2'), ('B_cut','A_cut'), ('A_cut','A_cut')]:
            with self.subTest(track=track), self.assertRaises(SpineFormatError):
                apply_animation_choices(self.source, {base:track})
        with self.assertRaises(SpineFormatError):
            apply_animation_choices(self.source[:-1], {'A_cut':'A_cut_v2'})

    def test_duplicate_names_rejected(self):
        # Introduce a second A_cut_v2 at the name field of A_cut_v3.
        start, _ = animation_ranges(self.source)['A_cut_v3']
        duplicate = self.source[:start-1] + b'2' + self.source[start:]
        with self.assertRaises(SpineFormatError):
            animation_ranges(duplicate)

    def test_json_and_json_disguised_as_binary_match_source_digest(self):
        for suffix in ('.json', '.skel', '.skel.bytes'):
            with self.subTest(suffix=suffix), tempfile.TemporaryDirectory() as folder:
                source = rig()
                source['skeleton']['spine'] = '4.1.24'
                path = Path(folder) / ('rig' + suffix)
                path.write_text(json.dumps(source))
                original = path.read_bytes()
                data, version, converted = convert_skeleton_file(str(path))
                self.assertTrue(converted)
                choices = {'A_cut':'A_cut_v2'}
                info = {'tracks': choices, 'sha256': hashlib.sha256(original).hexdigest()}
                self.assertEqual(self.check_tracks(data, choices), selected_skeleton(path, data, info))
                self.assertEqual(path.read_bytes(), original)
                path.write_bytes(original+b' ')
                with self.assertRaises(SpineFormatError):
                    selected_skeleton(path, data, info)


if __name__ == '__main__':
    unittest.main()
