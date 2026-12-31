"""The collector's match identity (python -m unittest tools/coletor/test_coletor.py): the index by date and time, with
the row's image only as the fallback, and the reading of the list rows' dates and types.

The screenshots are not versioned (capturas/): without capturas/casos-leitor/linhas/ the reading tests are skipped
(the index tests always run).
"""
import json
import os
import shutil
import sys
import tempfile
import unittest

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import coletor  # noqa: E402
import linha  # noqa: E402
from PIL import Image  # noqa: E402

ROWS = os.path.join(coletor.ROOT, 'capturas', 'casos-leitor', 'linhas')


class IndexTest(unittest.TestCase):

    def setUp(self):
        self.dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.dir)

    def test_the_date_is_the_identity(self):
        ix = coletor.Index(self.dir)
        key = np.full((27, 230), 100, dtype=np.float32)
        ix.add('a', key, '2026-11-30T23:51', 'Ranqueadas')
        # the same match with its row lit differently (a streak of light): still known by the date
        self.assertTrue(ix.known('2026-11-30T23:51', key + 40))
        # another match whose row looks the same: new, because the date differs
        self.assertFalse(ix.known('2026-11-30T23:23', key))
        # no date read: the image decides
        self.assertTrue(ix.known(None, key + 2))
        self.assertFalse(ix.known(None, key + 40))
        self.assertEqual(['2026-11-30T23:51'], [i['data_hora'] for i in coletor.Index(self.dir).items])

    def test_a_known_match_without_type_gets_it_from_the_list(self):
        ix = coletor.Index(self.dir)
        os.makedirs(os.path.join(self.dir, 'a'))
        json.dump({'arquivos': []}, open(os.path.join(self.dir, 'a', 'manifesto.json'), 'w'))
        ix.add('a', np.zeros((27, 230), dtype=np.float32), '2026-11-30T23:51', None)
        self.assertTrue(ix.known('2026-11-30T23:51', np.zeros((27, 230)), 'Ranqueadas Lendárias'))
        self.assertEqual('Ranqueadas Lendárias', coletor.Index(self.dir).items[0]['tipo'])
        self.assertEqual('Ranqueadas Lendárias', json.load(open(os.path.join(self.dir, 'a', 'manifesto.json'), encoding='utf-8'))['tipo'])


class AccountsTest(unittest.TestCase):
    """The user's other accounts (a smurf): their links in the configuration, and the index bounds each account's list
    by its own matches."""

    def setUp(self):
        self.dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.dir, ignore_errors=True)

    def test_the_accounts_come_from_the_configuration(self):
        cfg = {'link_perfil': 'https://a', 'contas': {'smurf': 'https://b', 'outra': {'link_perfil': 'https://c'}, 'vazia': ''}}
        self.assertEqual({'principal': 'https://a', 'smurf': 'https://b', 'outra': 'https://c'}, coletor.accounts(cfg))
        self.assertEqual('https://a', coletor.profile_link(cfg))
        self.assertEqual('https://b', coletor.profile_link(cfg, 'smurf'))
        with self.assertRaises(coletor.Stop):
            coletor.profile_link(cfg, 'vazia')

    def test_another_accounts_matches_do_not_bound_the_list(self):
        ix = coletor.Index(self.dir)
        ix.add('2026-12-01_100000', np.zeros(4, dtype=np.float32), '2026-11-10T20:00', 'Ranqueadas')
        ix.add('2026-12-02_100000', np.ones(4, dtype=np.float32), '2026-12-01T21:00', 'Ranqueadas', 'smurf')
        again = coletor.Index(self.dir)
        self.assertEqual(['principal', 'smurf'], [i['conta'] for i in again.items])
        # the smurf's oldest is 01/12: a screen of 20/11 is past it, but not past the main account's (10/11)
        self.assertTrue(coletor.past_oldest(again, ['2026-11-20T10:00'], 'smurf'))
        self.assertFalse(coletor.past_oldest(again, ['2026-11-20T10:00']))
        # entries from before accounts are the main one's
        again.items.append({'pasta': 'velha', 'data_hora': '2026-11-01T10:00', 'tipo': None})
        self.assertEqual(2, len(again.of_account('principal')))


class RecollectTest(unittest.TestCase):
    """coletar --recoletar: a match whose every folder was collected before the cutoff is collected again (a new
    folder; the old one stays), once; the others are skipped as always."""

    def setUp(self):
        self.dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.dir)

    def folder(self, name, when=None):
        os.makedirs(os.path.join(self.dir, name))
        man = {'arquivos': []}
        if when:
            man['coletado_em'] = when
        json.dump(man, open(os.path.join(self.dir, name, 'manifesto.json'), 'w'))

    def test_only_the_old_ones_again(self):
        ix = coletor.Index(self.dir)
        key = np.zeros((27, 230), dtype=np.float32)
        old, new = '2026-11-24T21:39', '2026-11-24T21:18'
        self.folder('2026-12-02_215230', '2026-12-02T22:03:19')   # the old collector
        self.folder('2026-12-02_225410', '2026-12-02T22:58:03')   # after the fixes
        ix.add('2026-12-02_215230', key, old, 'Ranqueadas Lendárias')
        ix.add('2026-12-02_225410', key + 50, new, 'Ranqueadas Lendárias')
        cut = coletor.FIXED_AT
        self.assertEqual('de novo', coletor.decide(ix, old, key, None, True, cut))
        self.assertEqual('pula', coletor.decide(ix, new, key + 50, None, True, cut))
        self.assertEqual('novo', coletor.decide(ix, '2026-11-23T20:00', key + 90, None, True, cut))
        # without --recoletar nothing changes: known is skipped going down, and ends the new ones otherwise
        self.assertEqual('pula', coletor.decide(ix, old, key, None, True))
        self.assertEqual('fim', coletor.decide(ix, old, key, None, False))
        # collected again: the new folder joins the index and the match is not collected a third time
        self.folder('2026-12-03_100000', '2026-12-03T10:04:00')
        ix.add('2026-12-03_100000', key, old, 'Ranqueadas Lendárias')
        self.assertEqual('pula', coletor.decide(ix, old, key, None, True, cut))
        self.assertEqual(2, len(ix.entries(old, key)))

    def test_the_match_just_collected_does_not_end_the_new_ones(self):
        ix = coletor.Index(self.dir)
        key = np.zeros((27, 230), dtype=np.float32)
        before, now = '2026-11-30T23:51', '2026-12-04T02:22'
        self.folder('2026-12-01_020352', '2026-12-01T02:10:00')
        ix.add('2026-12-01_020352', key, before, 'Ranqueadas')
        self.folder('2026-12-04_182253', '2026-12-04T18:30:00')
        ix.add('2026-12-04_182253', key + 50, now, 'Ranqueadas')
        mine = {'2026-12-04_182253'}
        # back on the list: the one this run collected is skipped, the next new one is collected, the old one ends it
        self.assertEqual('pula', coletor.decide(ix, now, key + 50, None, False, None, mine))
        self.assertEqual('novo', coletor.decide(ix, '2026-12-03T21:00', key + 90, None, False, None, mine))
        self.assertEqual('fim', coletor.decide(ix, before, key, None, False, None, mine))

    def test_the_history_stops_below_the_oldest_collected(self):
        ix = coletor.Index(self.dir)
        self.assertFalse(coletor.past_oldest(ix, ['2026-11-01T10:00']))   # nothing collected yet: the whole list
        self.folder('2026-12-01_020352', '2026-12-01T02:10:00')
        ix.add('2026-12-01_020352', np.zeros((27, 230), dtype=np.float32), '2026-11-22T21:56', 'Ranqueadas')
        self.assertFalse(coletor.past_oldest(ix, ['2026-11-22T22:12', '2026-11-22T21:56', '2026-11-21T20:00']))
        self.assertTrue(coletor.past_oldest(ix, ['2026-11-22T21:30', '2026-11-21T20:00']))
        self.assertFalse(coletor.past_oldest(ix, []))   # no date read on the screen: go on

    def test_when_a_folder_was_collected(self):
        ix = coletor.Index(self.dir)
        self.folder('2026-12-01_020352')   # an old manifest without coletado_em: the folder's name
        self.assertEqual('2026-12-01T02:03', ix.collected_at({'pasta': '2026-12-01_020352'}))
        # a cutoff that is only a day: every folder of the days before it
        ix.add('2026-12-01_020352', np.zeros((27, 230), dtype=np.float32), '2026-11-30T23:51', None)
        self.assertTrue(ix.stale('2026-11-30T23:51', None, '2026-12-02'))
        self.assertFalse(ix.stale('2026-11-30T23:51', None, '2026-12-01'))


CFG = {'link_perfil': 'https://eu', 'contas': {'smurf': 'https://smurf'}, 'colegas': {'Ana': 'https://ana', 'Beto': {'link_perfil': 'https://beto'}}}


class Args:
    """The command line's defaults."""
    conta, todas, colegas, sem_dicas, todas_as_dicas, dicas = None, False, False, False, False, None

    def __init__(self, **kw):
        self.__dict__.update(kw)


class FriendsTest(unittest.TestCase):
    """The accounts of friends who gave permission: apart from the user's own in the configuration, in the index and in
    what is erased."""

    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.env = os.environ.get('COLETOR_CONFIG')
        os.environ['COLETOR_CONFIG'] = os.path.join(self.dir, 'config', 'config.yml')
        os.makedirs(os.path.join(self.dir, 'config'))
        import yaml
        with open(os.environ['COLETOR_CONFIG'], 'w', encoding='utf-8') as f:
            yaml.safe_dump(CFG, f)
        self.out = os.path.join(self.dir, 'coletadas')
        os.makedirs(self.out)

    def tearDown(self):
        if self.env is None:
            del os.environ['COLETOR_CONFIG']
        else:
            os.environ['COLETOR_CONFIG'] = self.env
        shutil.rmtree(self.dir, ignore_errors=True)

    def folder(self, name, golds=None, **manifest):
        path = os.path.join(self.out, name)
        os.makedirs(path)
        with open(os.path.join(path, 'manifesto.json'), 'w', encoding='utf-8') as f:
            json.dump(dict({'coletado_em': '2026-12-20T10:00:00', 'arquivos': []}, **manifest), f)
        if golds:
            cells = {k: [{'coluna': 'Total de ouro', 'valor': float(g)}] for k, g in golds.items()}
            with open(os.path.join(path, 'dados.json'), 'w', encoding='utf-8') as f:
                json.dump({'dados': {'geral': cells}}, f)
        return path

    def test_friends_are_not_the_users_accounts(self):
        self.assertEqual({'principal': 'https://eu', 'smurf': 'https://smurf'}, coletor.accounts(CFG))
        self.assertEqual({'Ana': 'https://ana', 'Beto': 'https://beto'}, coletor.friends(CFG))
        self.assertEqual(['principal', 'smurf', 'Ana', 'Beto'], list(coletor.everyone(CFG)))
        self.assertEqual('https://beto', coletor.profile_link(CFG, 'Beto'))
        with self.assertRaises(coletor.Stop):   # one name for two people would mix their matches
            coletor.friends({'link_perfil': 'https://eu', 'contas': {'Ana': 'https://x'}, 'colegas': {'Ana': 'https://y'}})
        with self.assertRaises(coletor.Stop):   # and one profile under two names would bring each match twice
            coletor.friends({'link_perfil': 'https://eu', 'colegas': {'Ana': 'https://eu'}})

    def test_which_accounts_a_run_takes(self):
        self.assertEqual(['principal'], coletor.chosen(CFG, Args()))
        self.assertEqual(['Beto', 'smurf'], coletor.chosen(CFG, Args(conta=['Beto', 'smurf', 'Beto'])))
        self.assertEqual(['Ana', 'Beto'], coletor.chosen(CFG, Args(colegas=True)))
        self.assertEqual(['principal', 'smurf', 'Ana', 'Beto'], coletor.chosen(CFG, Args(todas=True)))
        with self.assertRaises(coletor.Stop):   # before the phone is touched, not after an hour
            coletor.chosen(CFG, Args(conta=['principal', 'Caio']))

    def test_how_many_tooltips(self):
        self.assertEqual('uteis', coletor.tips_for(Args(), False))
        self.assertEqual('essenciais', coletor.tips_for(Args(), True))
        self.assertEqual('uteis', coletor.tips_for(Args(dicas='uteis'), True))
        self.assertEqual('nenhuma', coletor.tips_for(Args(sem_dicas=True), False))

    def test_two_peoples_matches_of_the_same_minute(self):
        ix = coletor.Index(self.out)
        key = np.zeros((27, 230), dtype=np.float32)
        golds = dict(zip(['a%d' % n for n in range(1, 6)] + ['i%d' % n for n in range(1, 6)], range(9000, 10000, 100)))
        self.folder('2026-12-20_100000', golds, conta='principal', data_hora='2026-12-19T21:10')
        ix.add('2026-12-20_100000', key, '2026-12-19T21:10', 'Ranqueadas')
        # known in the user's list, new in the friend's
        self.assertEqual('pula', coletor.decide(ix, '2026-12-19T21:10', key, None, True))
        self.assertEqual('novo', coletor.decide(ix, '2026-12-19T21:10', key, None, True, account='Ana'))
        # the friend's gold is one of the ten: they played it together; another gold, or none read: another match
        self.assertEqual('2026-12-20_100000', ix.seen_by_another('2026-12-19T21:10', 9300, 'Ana')['pasta'])
        self.assertIsNone(ix.seen_by_another('2026-12-19T21:10', 9333, 'Ana'))
        self.assertIsNone(ix.seen_by_another('2026-12-19T21:10', None, 'Ana'))
        self.assertIsNone(ix.seen_by_another('2026-12-19T21:11', 9300, 'Ana'))
        self.assertIsNone(ix.seen_by_another('2026-12-19T21:10', 9300))   # its own entry is not "another"

    def test_a_friend_is_erased_and_nobody_else(self):
        ix = coletor.Index(self.out)
        key = np.zeros((2, 2), dtype=np.float32)
        self.folder('p1', conta='principal', tambem_de=['Ana', 'Beto'])
        self.folder('p2', conta='Ana', colega=True)
        self.folder('p3', conta='Beto', colega=True)
        self.folder('p4', conta='smurf')
        for name, account in (('p1', None), ('p1', 'Ana'), ('p2', 'Ana'), ('p2', 'Beto'), ('p3', 'Beto'), ('p4', 'smurf')):
            ix.add(name, key, '2026-12-19T21:1%s' % name[1], None, account)
        os.makedirs(os.path.join(self.out, 'elo'))
        for n in ('ana.webp', 'smurf.webp'):
            open(os.path.join(self.out, 'elo', n), 'w').close()
        with open(os.path.join(self.out, 'elo', 'elo.json'), 'w', encoding='utf-8') as f:
            json.dump([{'conta': 'Ana', 'arquivo': 'ana.webp'}, {'conta': 'smurf', 'arquivo': 'smurf.webp'}], f)
        self.assertEqual({'p2'}, coletor.forget('Ana', self.out))
        self.assertEqual(['elo', 'indice.json', 'p1', 'p3', 'p4'], sorted(os.listdir(self.out)))
        # Beto's entry pointed to Ana's folder: it goes too, so that his side is collected
        self.assertEqual([('p1', 'principal'), ('p3', 'Beto'), ('p4', 'smurf')], [(i['pasta'], i['conta']) for i in coletor.Index(self.out).items])
        with open(os.path.join(self.out, 'p1', 'manifesto.json'), encoding='utf-8') as f:
            self.assertEqual(['Beto'], json.load(f)['tambem_de'])
        self.assertEqual(['elo.json', 'smurf.webp'], sorted(os.listdir(os.path.join(self.out, 'elo'))))
        for own in ('principal', 'smurf'):
            with self.assertRaises(coletor.Stop):
                coletor.forget(own, self.out)
        self.assertTrue(os.path.isdir(os.path.join(self.out, 'p4')))

    def test_the_main_account_logged_in_stops_the_run(self):
        # the profile's bar says which account is open on the phone ("aberta"): the main one takes no automation
        coletor.guard_main(CFG, 'principal', 'outra', False)
        coletor.guard_main(CFG, 'smurf', 'aberta', False)
        coletor.guard_main(CFG, 'principal', 'aberta', True)
        with self.assertRaises(coletor.Fatal):
            coletor.guard_main(CFG, 'principal', 'aberta', False)


class RunTest(unittest.TestCase):
    """What a run leaves behind when it is stopped, and one collector at a time."""

    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.out, coletor.OUT = coletor.OUT, self.dir

    def tearDown(self):
        coletor.OUT = self.out
        shutil.rmtree(self.dir, ignore_errors=True)

    def test_a_match_cut_in_the_middle_is_thrown_away(self):
        for name, files in (('2026-12-20_100000', ['manifesto.json']), ('2026-12-20_110000', [coletor.UNFINISHED, '01-placar.webp'])):
            os.makedirs(os.path.join(self.dir, name))
            for f in files:
                open(os.path.join(self.dir, name, f), 'w').close()
        coletor.clean_unfinished()
        self.assertEqual(['2026-12-20_100000'], os.listdir(self.dir))

    def test_only_one_collector_on_the_phone(self):
        with coletor.Lock():
            with self.assertRaises(coletor.Stop):
                with coletor.Lock():
                    pass
        with coletor.Lock():
            pass   # let go of

    def test_the_index_is_never_left_half_written(self):
        ix = coletor.Index(self.dir)
        ix.add('a', np.zeros((2, 2), dtype=np.float32), '2026-12-19T21:10', None)
        self.assertEqual(['indice.json'], os.listdir(self.dir))
        self.assertEqual(1, len(coletor.Index(self.dir).items))


class RankedTest(unittest.TestCase):
    """Only the two ranked queues are collected, and a faded row does not hide one."""

    @staticmethod
    def label(name, light, shift=0):
        """A type's label as the list draws it: warm gray on the blue panel, more or less faded."""
        mask = next(t['mascara'] for t in linha.Types().items if t['nome'] == name)
        m = np.asarray(Image.fromarray((np.array(mask) * 255).astype(np.uint8)).resize((365, 42), Image.BILINEAR)) / 255.0
        m = np.roll(m, shift, axis=0)[:, :, None]
        panel, text = np.array([28, 48, 88.0]), np.array([190, 185, 165.0])
        return Image.fromarray((panel + (text - panel) * m * light).astype(np.uint8), 'RGB')

    def test_the_label_is_read_on_a_faded_row(self):
        types = linha.Types()
        for name in linha.RANKED:
            for light in (1.0, 0.5, 0.3):
                for shift in (0, 4, -4):
                    self.assertEqual(name, types.name(self.label(name, light, shift), learn=False), (name, light, shift))

    def test_what_is_wanted(self):
        self.assertTrue(coletor.wanted('Ranqueadas') and coletor.wanted('Ranqueadas Lendárias'))
        self.assertFalse(coletor.wanted('tipo-3') or coletor.wanted('Normal') or coletor.wanted(None))
        self.assertTrue(coletor.wanted('tipo-3', True))

    def test_the_name_corrects_an_old_unnamed_type(self):
        with tempfile.TemporaryDirectory() as d:
            ix, key = coletor.Index(d), np.zeros((2, 2), dtype=np.float32)
            ix.add('a', key, '2026-12-19T21:10', 'tipo-2')
            ix.known('2026-12-19T21:10', key, 'tipo-4')
            self.assertEqual('tipo-2', ix.items[0]['tipo'])
            ix.known('2026-12-19T21:10', key, 'Ranqueadas Lendárias')
            self.assertEqual('Ranqueadas Lendárias', ix.items[0]['tipo'])

    def test_the_list_goes_past_the_others_to_the_first_ranked_already_collected(self):
        rows = {1: ('2026-12-20T23:00', 'Personalizado'), 2: ('2026-12-20T22:00', 'Ranqueadas'), 3: ('2026-12-20T21:00', 'Normal'),
                4: ('2026-12-20T20:00', 'Ranqueadas Lendárias'), 5: ('2026-12-20T19:00', 'Ranqueadas')}
        self.assertEqual((['2026-12-20T22:00'], {'2026-12-20T23:00': 'Personalizado', '2026-12-20T21:00': 'Normal'}), self.go_down(rows, False))
        self.assertEqual((['2026-12-20T23:00', '2026-12-20T22:00', '2026-12-20T21:00'], {}), self.go_down(rows, True))

    def test_the_end_of_the_list_is_seen_by_its_rows(self):
        # at the end the list bounces: every swipe "moves" the screen, and the rows are the same (27/12/2026, forever)
        rows = {100: ('2026-12-20T23:00', 'Normal'), 300: ('2026-12-20T22:00', 'Normal')}
        swipes = []

        def bounce(*a):
            swipes.append(1)
            if len(swipes) > 20:
                raise AssertionError('rolou sem fim')
            return True
        self.assertEqual([], self.go_down(rows, False, bounce)[0])
        self.assertEqual(3, len(swipes))
        swipes.clear()
        self.assertEqual([], self.go_down({}, False, bounce)[0])   # a list with nothing ends too
        self.assertTrue(coletor.same_rows([(100, 'a'), (300, None)], [(108, 'a'), (296, None)]))
        self.assertFalse(coletor.same_rows([(100, 'a')], [(300, 'a')]))   # the same match further up: it moved
        self.assertFalse(coletor.same_rows([(100, 'a')], [(100, 'b')]))

    def go_down(self, rows, every, scroll=lambda *a: False):
        """One account's list on a phone that is not there, with the 20:00 match already collected."""
        from unittest import mock
        with tempfile.TemporaryDirectory() as d:
            run = coletor.Run.__new__(coletor.Run)
            key = np.zeros((2, 2), dtype=np.float32)
            run.cfg, run.screens, run.types, run.index, run.champion = CFG, {}, None, coletor.Index(d), None
            run.index.add('ja', key, '2026-12-20T20:00', 'Ranqueadas Lendárias')
            run.p, run.did, run.skipped = mock.Mock(sx=1, sy=1), {'principal': 0}, {}
            run.args = Args(da_mais_antiga=False, historico=False, dia=None, recoletar=None, ate_o_fim=False, limite=10, todos_os_tipos=every)
            taken = []

            def match(account, friend, img, y, key, date, kind, again, gold):
                taken.append(date)
                run.did[account] += 1
                run.index.add('p%d' % y, key, date, kind)
                return 'p%d' % y
            run.match = match
            with mock.patch.multiple(coletor, find_buttons=lambda *a: sorted(rows), match_key=lambda s, i, y, *a: (None, key),
                                     read_row=lambda s, i, y, *a: rows[y], gold_crop=lambda *a: None, ref_path=lambda n: None,
                                     scroll=scroll), \
                    mock.patch.object(coletor.Image, 'open', lambda *a: None), mock.patch.object(linha, 'read_gold', lambda *a: None):
                run.go_down('principal')
            return taken, run.skipped.get('principal', {})


class FastTest(unittest.TestCase):
    """The program on the phone (agente/, motor.py, rapido.py)."""

    def test_the_program_kept_is_the_one_in_the_source(self):
        # agente.jar is versioned (nobody needs the Android SDK to collect): built from this very Agent.java
        sys.path.insert(0, os.path.join(HERE, 'agente'))
        import compilar
        with open(os.path.join(HERE, 'agente', 'agente.txt'), encoding='utf-8') as f:
            self.assertEqual(f.read().strip(), compilar.source_mark(), 'rode tools/coletor/agente/compilar.py')

    def test_a_tooltip_belongs_to_the_bar_tapped(self):
        import rapido
        # an ally's opens to the right of the bar, an enemy's to the left (13,000 collected ones)
        self.assertTrue(rapido.belongs((583, 200, 1130, 640), (600, 346), 'a'))
        self.assertTrue(rapido.belongs((659, 200, 1200, 640), (600, 346), 'a'))
        self.assertFalse(rapido.belongs((783, 200, 1330, 640), (600, 346), 'a'))   # the next column's
        self.assertTrue(rapido.belongs((1340, 200, 1891, 640), (1838, 346), 'i'))
        self.assertFalse(rapido.belongs((1140, 200, 1691, 640), (1838, 346), 'i'))

    def test_the_picture_of_the_wire_comes_back_the_same(self):
        import zlib
        import motor
        rng = np.random.default_rng(1)
        img = rng.integers(0, 255, (300, 40, 3), dtype=np.uint8)
        bands = []
        for y in range(0, 300, 128):   # as the agent packs: each row minus the one above, per band
            b = img[y:y + 128].astype(np.int16)
            d = b.copy()
            d[1:] -= b[:-1]
            bands.append(zlib.compress((d & 255).astype(np.uint8).tobytes()))
        self.assertTrue(np.array_equal(img, np.asarray(motor.Motor.image(bands, 40))))


@unittest.skipUnless(os.path.isdir(ROWS), 'sem capturas/casos-leitor/linhas (as prints não são versionadas)')
class RowTest(unittest.TestCase):

    def test_dates_and_types(self):
        truth = json.load(open(os.path.join(HERE, 'casos', 'gabarito-linhas.json'), encoding='utf-8'))
        models = linha.load_models()
        types = linha.Types()
        for stem, want in truth['datas'].items():
            self.assertEqual(want, linha.read_date(Image.open(os.path.join(ROWS, stem + '.png')), models), stem)
        for stem, want in truth['tipos'].items():
            self.assertEqual(want, types.name(Image.open(os.path.join(ROWS, stem + '.png')), learn=False), stem)

    def test_a_list_screenshot(self):
        import yaml
        screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
        img = Image.open(os.path.join(ROWS, 'l00.png')).convert('RGB')
        button = Image.open(os.path.join(coletor.REFS, 'botao.png')) if os.path.exists(os.path.join(coletor.REFS, 'botao.png')) else None
        if button is None:
            self.skipTest('sem as referências do coletor')
        got = [coletor.read_row(screens, img, y, 1, 1, linha.Types())
               for y in coletor.find_buttons(screens, img, button, 1, 1)]
        self.assertEqual([('2026-11-30T23:51', 'Ranqueadas'), ('2026-11-30T23:23', 'Ranqueadas'),
                          ('2026-11-30T22:57', 'Ranqueadas'), ('2026-11-30T22:38', 'Ranqueadas')], [g for g in got if g[0]])


    def test_only_the_champions_rows(self):
        import glob
        import yaml
        refs = linha.champion_refs('Ornn')
        shots = sorted(glob.glob(os.path.join(ROWS, 'l*.png')))
        if not refs or len(shots) < 20 or not os.path.exists(os.path.join(coletor.REFS, 'botao.png')):
            self.skipTest('sem o retrato de Ornn ou as prints da lista inteira')
        screens = yaml.safe_load(open(os.path.join(HERE, 'telas.yml'), encoding='utf-8'))
        button = Image.open(os.path.join(coletor.REFS, 'botao.png'))
        types = linha.Types()
        seen = {}
        for path in shots:
            img = Image.open(path).convert('RGB')
            for y in coletor.find_buttons(screens, img, button, 1, 1):
                date, _ = coletor.read_row(screens, img, y, 1, 1, types)
                portrait = linha.portrait_crop(screens, img, y)
                if date and portrait is not None:
                    seen.setdefault(date, linha.is_champion(portrait, refs))
        # the T23 season up to 30/11/2026: 50 matches, 21 of them with Ornn (none on 30/11: K'Sante)
        self.assertEqual(50, len(seen))
        self.assertEqual(21, sum(seen.values()))
        self.assertFalse(seen['2026-11-30T23:51'])
        self.assertTrue(seen['2026-11-22T22:39'])


class ForegroundTest(unittest.TestCase):
    """A notification takes the focus for a few seconds: wait for the game, stop only if it does not come back."""

    def phone(self, focuses):
        p = coletor.Phone.__new__(coletor.Phone)
        seq = iter(focuses)
        p.focus = lambda: next(seq)
        return p

    def setUp(self):
        self.sleep = coletor.time.sleep
        coletor.time.sleep = lambda s: None

    def tearDown(self):
        coletor.time.sleep = self.sleep

    def test_a_banner_that_goes_away(self):
        game = 'mCurrentFocus=Window{1 u0 %s/UnityPlayerActivity}' % coletor.GAME
        self.phone([None, None, game]).in_game(force=True)

    def test_another_app_that_stays(self):
        other = 'mCurrentFocus=Window{2 u0 com.whatsapp/Conversation}'
        with self.assertRaises(coletor.Stop):
            self.phone([other] * 100).in_game(force=True, grace=0)


class StaleTooltipTest(unittest.TestCase):
    """A tooltip that did not close: the next bar's tap falls on it and the screen is the same tooltip again (the first
    enemy's in "Dano sofrido", 02/12/2026). It closes it away from it and taps again."""

    def setUp(self):
        self.dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.dir, ignore_errors=True)

    def screen(self, box, shade):
        img = Image.new('RGB', (2756, 1268), (17, 20, 28))
        img.paste(Image.new('RGB', (box[2] - box[0], box[3] - box[1]), shade), box[:2])
        # something that is not flat, so that two tooltips differ by content too
        img.paste(Image.new('RGB', (40, 20), (230, 190, 80)), (box[0] + 30 + shade[0] % 50, box[1] + 40))
        return img

    def test_the_stale_tooltip_is_closed_and_tapped_again(self):
        base = Image.new('RGB', (2756, 1268), (17, 20, 28))
        first = self.screen((1340, 200, 1889, 639), (60, 60, 60))
        second = self.screen((1340, 216, 1889, 798), (90, 90, 90))
        shots = iter([first, first, second])
        taps = []

        bands = []

        class FakePhone:
            sx = sy = 1.0
            ref_h = 1268
            t = {'estatisticas': {'fechar_dica': [1376, 120], 'fechar_dica_lados': {'a': [2000, 120], 'i': [900, 120]}}}

            def xy(self, p):
                return int(p[0]), int(p[1])

            def tap(self, p, wait=None):
                taps.append(tuple(p))

            def tap_shot(self, steps, rows=None):
                # the closing taps of the last tooltip go in the same adb call as the next bar's tap
                taps.extend(tuple(at) for at, _ in steps)
                bands.append(rows)
                return next(shots)

        m = coletor.Match(FakePhone(), self.dir)
        m.tooltip(base, 'i1', 'dica i1', (1838, 346), 'i')
        m.close_tip('i')
        m.tooltip(base, 'i2', 'dica i2', (1838, 504), 'i')
        m.finish()
        self.assertEqual(['i1.webp', 'i2.webp'], [f['arquivo'] for f in m.files])
        self.assertTrue(os.path.exists(os.path.join(self.dir, 'i2.webp')))   # saved beside the phone's work
        self.assertEqual((184, 840), bands[-1])   # only the rows a tooltip of the bar at y 504 can be in
        self.assertEqual(216 - 12, m.files[1]['recorte'][1])   # the second tooltip's own crop, not the first's again
        # i1, closed on the left; i2 fell on i1's tooltip; closed left, middle and right; i2 again
        self.assertEqual([(1838, 346), (900, 120), (1838, 504), (900, 120), (1376, 120), (2000, 120), (1838, 504)], taps)


ELO_CASES = os.path.join(coletor.ROOT, 'capturas', 'casos-leitor', 'elo')


class QuietTest(unittest.TestCase):
    """The phone's sound during a collection."""

    class Speaker:
        def __init__(self, volume, mutes=True):
            self.volume, self.mutes, self.muted = volume, mutes, False

        def run(self, *args):
            if '--get' in args:
                return '[V] will get volume\n[V] volume is %d in range [0..15]' % (0 if self.muted else self.volume)
            if 'audio' in args:
                self.muted = self.mutes and 'adj-mute' in args
            else:
                self.volume = int(args[-1])
            return ''

    def test_the_volume_comes_back_even_after_a_killed_run(self):
        with tempfile.TemporaryDirectory() as d:
            path = os.path.join(d, 'volume.json')
            for mutes in (True, False):
                p = self.Speaker(9, mutes)
                coletor.Quiet(p, path, 0).on()
                self.assertEqual((p.muted, p.volume), (True, 9) if mutes else (False, 0))
                # killed here: the next run, or "som", gives it back, never keeping the zero as the volume
                coletor.Quiet(p, path, 0).on()
                with open(path, encoding='utf-8') as f:
                    self.assertEqual(json.load(f), {'volume': 9})
                coletor.Quiet(p, path, 0).off()
                self.assertEqual((p.muted, p.volume, os.path.exists(path)), (False, 9, False))
                coletor.Quiet(p, path, 0).off()
                self.assertEqual(p.volume, 9)

    def test_a_phone_already_silent_stays_so(self):
        with tempfile.TemporaryDirectory() as d:
            p = self.Speaker(0)
            coletor.Quiet(p, os.path.join(d, 'volume.json'), 0).on()
            coletor.Quiet(p, os.path.join(d, 'volume.json'), 0).off()
            self.assertEqual((p.muted, p.volume), (False, 0))


@unittest.skipUnless(os.path.exists(os.path.join(ELO_CASES, 'gabarito.json')), 'sem as prints da tela da temporada')
class EloTest(unittest.TestCase):
    """The profile's season screen (tools/coletor/elo.py): both queues of both accounts, the legendary label on two
    lines in one of them; the screen check against the seasons' hall and the profile."""

    def test_both_accounts_read_as_the_screen_says(self):
        import elo
        truth = json.load(open(os.path.join(ELO_CASES, 'gabarito.json'), encoding='utf-8'))
        for name, want in truth.items():
            got = elo.read(Image.open(os.path.join(ELO_CASES, name)), learn=False)
            self.assertEqual(want['temporada'], got['temporada'], name)
            for q in elo.QUEUES:
                for k in ('elo', 'divisao', 'pontos', 'partidas', 'vitorias_pct'):
                    self.assertEqual(want[q][k], got[q][k], '%s %s %s' % (name, q, k))

    def test_only_the_season_screen_passes_the_check(self):
        import elo
        self.assertTrue(elo.is_season_screen(Image.open(os.path.join(ELO_CASES, 'principal.png'))))
        self.assertTrue(elo.is_season_screen(Image.open(os.path.join(ELO_CASES, 'smurf.png'))))
        self.assertFalse(elo.is_season_screen(Image.open(os.path.join(ELO_CASES, 'principal-hall.png'))))

    def test_the_division_is_read_from_the_glyphs(self):
        import elo
        h = 20
        mask = np.zeros((h, 60), dtype=bool)
        mask[:, 2:5] = True                 # I
        for y in range(h):                  # V: wide at the top, one column at the bottom
            half = int((h - 1 - y) * 0.45)
            mask[y, 20 - half] = mask[y, 20 + half] = True
        self.assertEqual(4, elo.roman(mask, [(2, 5, 0, h), (11, 30, 0, h)], h))
        self.assertEqual(2, elo.roman(mask, [(2, 5, 0, h), (2, 5, 0, h)], h))


if __name__ == '__main__':
    unittest.main()
