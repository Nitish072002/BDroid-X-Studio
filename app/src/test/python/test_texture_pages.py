"""Numbered atlas pages must stay with their skin (Dalvi = illust_dating20)."""
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'main/python'))
import pc_skins
import resolver

INDEX = {'exact': {'illust_dating20': {'dalvi': 12}, 'illust_dating2': {'morpeah': 12},
                   'illust_dating22': {'other': 12}}, 'bundles': {}}
PAGES = ['illust_dating20.png'] + ['illust_dating20%d.png' % n for n in range(2, 11)]
RIG = ['illust_dating20.skel', 'illust_dating20.atlas']


def scan(files):
    return resolver.resolve_mod_folder(files, INDEX)


class TexturePagesTest(unittest.TestCase):
    def assert_one_dalvi(self, result, files):
        self.assertNotIn('parts', result)
        self.assertEqual(result['resolutionState'], 'KNOWN')
        self.assertEqual(result['targetHash'], 'dalvi')
        self.assertEqual(result['unresolvedFiles'], [])
        self.assertEqual(set(result['pcFiles'].values()), {f.rsplit('/', 1)[-1] for f in files})

    def test_full_skin_keeps_every_page_and_name(self):
        files = ['d/' + f for f in RIG + PAGES]
        self.assert_one_dalvi(scan(files + ['d/illust_dating20.modfile']), files)

    def test_underscore_pages_and_texture_folder(self):
        files = RIG + ['textures/illust_dating20.png', 'textures/illust_dating20_2.png']
        self.assert_one_dalvi(scan(files), files)

    def test_texture_only_mod_without_first_page(self):
        files = PAGES[4:]
        self.assert_one_dalvi(scan(files), files)

    def test_real_skin_with_similar_number_stays_separate(self):
        files = ['a/illust_dating2.skel', 'a/illust_dating2.atlas', 'a/illust_dating2.png',
                 'a/illust_dating22.skel', 'a/illust_dating22.atlas', 'a/illust_dating22.png']
        parts = scan(files)['parts']
        self.assertEqual({p['targetHash'] for p in parts}, {'morpeah', 'other'})

    def test_android_page_names_are_aligned_in_numeric_order(self):
        base = 'illust_dating20'
        with tempfile.TemporaryDirectory() as d:
            names = [base, base + '_2', base + '_10']
            for n in names:
                Path(d, n + '.png').write_bytes(n.encode())
            Path(d, base + '.atlas').write_text(''.join('%s.png\nsize: 1,1\n\n' % n for n in names))
            slots = [base, base + '2', base + '3']
            self.assertTrue(pc_skins.align_texture_pages(d, base, slots))
            self.assertEqual(Path(d, base + '2.png').read_bytes(), (base + '_2').encode())
            self.assertEqual(Path(d, base + '3.png').read_bytes(), (base + '_10').encode())


if __name__ == '__main__':
    unittest.main()
