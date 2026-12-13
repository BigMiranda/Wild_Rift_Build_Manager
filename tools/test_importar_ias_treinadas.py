"""The import of AIs trained on another computer (python -m unittest tools/test_importar_ias_treinadas.py)."""
import json
import os
import sqlite3
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import importar_ias_treinadas as I  # noqa: E402

SCHEMA = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'backend', 'src', 'main', 'resources', 'schema.sql')


def database():
    db = sqlite3.connect(':memory:')
    with open(SCHEMA, encoding='utf-8') as f:
        db.executescript(f.read())
    db.execute('PRAGMA user_version = 39')
    return db


def policy(db, champion, version, created, parent=None, accepted=1):
    db.execute("INSERT INTO arena_policy (champion, objective, version, accepted, weights_json, obs_schema, actions, created_at, "
               "parent_id, game_patch) VALUES (?, 'liga', ?, ?, '{}', 4, 38, ?, ?, '7.3g')", (champion, version, accepted, created, parent))
    return db.execute('SELECT last_insert_rowid()').fetchone()[0]


def validation(db, pid, owner, champion, created, mean=60.0):
    db.execute("INSERT INTO ai_validation (policy_id, owner, champion, bank, mean, tactical_mean, matrix, created_at) "
               "VALUES (?, ?, ?, 'banco', ?, 50, '{}', ?)", (pid, owner, champion, mean, created))


def queue(db, owner, status, pid, created):
    db.execute("INSERT INTO ai_training_queue (patch, owner, kind, position, budget, status, result, policy_id, created_at, updated_at) "
               "VALUES ('7.3g', ?, 'campeao', 1, 'rapido', ?, ?, ?, ?, ?)",
               (owner, status, json.dumps({'policyId': pid, 'accepted': status == 'aceita'}), pid, created, created))


def result(db, pid, champion):
    db.execute("INSERT INTO ai_result (policy_id, champion, scenario_key, enemies, enemy_classes, map, minute, impression, won, clean, "
               "died, duration, health, source, created_at) VALUES (?, ?, 'k', '[]', '[]', 'rota', 10, '', 1, 0, 0, 20, 0.5, 'treino', 'x')",
               (pid, champion))


def one(db, sql, args=()):
    return db.execute(sql, args).fetchone()


class ImportTest(unittest.TestCase):

    def setUp(self):
        # what both computers had: Darius v1 and the Mage class v1, with the tactical rules measured on Darius
        self.real = database()
        self.copy = database()
        for db in (self.real, self.copy):
            policy(db, 'Darius', 1, '2026-12-01T10:00')
            policy(db, 'class:Mago', 1, '2026-12-01T11:00')
            validation(db, None, 'Darius', 'Darius', '2026-12-01T12:00')
        # the other computer's campaign: the Mage class v2, Ahri v1 from it (refused), Darius v2
        mage2 = policy(self.copy, 'class:Mago', 2, '2026-12-06T01:00', parent=2)
        ahri = policy(self.copy, 'Ahri', 1, '2026-12-06T02:00', parent=mage2, accepted=0)
        darius2 = policy(self.copy, 'Darius', 2, '2026-12-06T03:00', parent=1)
        validation(self.copy, mage2, 'class:Mago', '*', '2026-12-06T01:30')
        validation(self.copy, mage2, 'class:Mago', 'Ahri', '2026-12-06T01:31')
        validation(self.copy, ahri, 'Ahri', 'Ahri', '2026-12-06T02:30')
        validation(self.copy, darius2, 'Darius', 'Darius', '2026-12-06T03:30')
        validation(self.copy, None, 'Ahri', 'Ahri', '2026-12-06T02:31')
        queue(self.copy, 'class:Mago', 'aceita', mage2, '2026-12-06T00:59')
        queue(self.copy, 'Ahri', 'recusada', ahri, '2026-12-06T01:59')
        queue(self.copy, 'Darius', 'aceita', darius2, '2026-12-06T02:59')
        queue(self.copy, 'Ornn', 'pendente', None, '2026-12-06T03:59')
        queue(self.copy, 'Irelia', 'sem_melhora', None, '2026-12-06T04:59')   # nothing saved, but the attempt counts
        result(self.copy, darius2, 'Darius')
        # meanwhile, this computer trained a Darius v2 of its own
        policy(self.real, 'Darius', 2, '2026-12-05T20:00')
        self.copy.commit()
        self.real.commit()

    def test_the_new_ais_come_with_their_matrices_queue_and_history(self):
        out = I.run(self.copy, self.real)
        self.assertIsNone(out['erro'])
        self.assertEqual([(p['campeao'], p['versao']) for p in out['politicas']], [('class:Mago', 2), ('Ahri', 1), ('Darius', 3)])
        self.assertTrue(any('Darius v2' in w and 'v3' in w for w in out['avisos']))
        mage2 = one(self.real, "SELECT id FROM arena_policy WHERE champion = 'class:Mago' AND version = 2")[0]
        ahri = one(self.real, "SELECT id, parent_id FROM arena_policy WHERE champion = 'Ahri'")
        self.assertEqual(ahri[1], mage2)   # the parent follows its new id
        darius3 = one(self.real, "SELECT id, parent_id FROM arena_policy WHERE champion = 'Darius' AND version = 3")
        self.assertEqual(darius3[1], 1)    # the parent both had keeps the real id
        # the matrices point to the new ids; the tactical rules' new one comes too, the shared one is not repeated
        self.assertEqual(out['validacoes'], 5)
        self.assertEqual(one(self.real, "SELECT COUNT(*) FROM ai_validation WHERE policy_id = ? AND champion = 'Ahri'", (mage2,))[0], 1)
        self.assertEqual(one(self.real, 'SELECT COUNT(*) FROM ai_validation WHERE policy_id = ?', (darius3[0],))[0], 1)
        self.assertEqual(one(self.real, "SELECT COUNT(*) FROM ai_validation WHERE policy_id IS NULL AND champion = 'Darius'")[0], 1)
        # the finished queue rows (not the pending one), with the result's policy remapped
        self.assertEqual(out['fila'], 4)
        row = one(self.real, "SELECT policy_id, result, campaign FROM ai_training_queue WHERE owner = 'Ahri'")
        self.assertEqual(row[0], ahri[0])
        self.assertEqual(json.loads(row[1])['policyId'], ahri[0])
        self.assertIn('outro computador', row[2])
        self.assertIsNone(one(self.real, "SELECT 1 FROM ai_training_queue WHERE owner = 'Ornn'"))
        self.assertEqual(one(self.real, "SELECT status, policy_id FROM ai_training_queue WHERE owner = 'Irelia'"), ('sem_melhora', None))
        self.assertEqual(one(self.real, 'SELECT policy_id FROM ai_result')[0], darius3[0])

    def test_a_second_import_copies_nothing(self):
        I.run(self.copy, self.real)
        again = I.run(self.copy, self.real)
        self.assertEqual((again['politicas'], again['validacoes'], again['fila'], again['resultados']), ([], 0, 0, 0))

    def test_simulating_writes_nothing(self):
        out = I.run(self.copy, self.real, simulate=True)
        self.assertEqual(len(out['politicas']), 3)
        self.assertEqual(out['validacoes'], 5)
        self.assertEqual(one(self.real, 'SELECT COUNT(*) FROM arena_policy')[0], 3)
        self.assertEqual(one(self.real, 'SELECT COUNT(*) FROM ai_validation')[0], 1)

    def test_a_database_of_another_version_is_refused(self):
        self.copy.execute('PRAGMA user_version = 38')
        out = I.run(self.copy, self.real)
        self.assertIn('versões diferentes', out['erro'])
        self.assertEqual(one(self.real, 'SELECT COUNT(*) FROM arena_policy')[0], 3)


if __name__ == '__main__':
    unittest.main()
