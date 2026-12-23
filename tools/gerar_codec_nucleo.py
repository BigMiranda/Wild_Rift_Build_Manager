"""Rodada 36: writes nucleo/.../nucleo/FightCodec.java, the fight core's reading and writing of its types as a plain tree
(maps, lists, numbers, texts), from the compiled classes' public fields (javap). Run after changing a field of a type
that goes into a fight or comes out of one:

    cd backend && ./mvnw -f ../nucleo/pom.xml compile && cd .. && python tools/gerar_codec_nucleo.py

The backend test FightCodecTest fails when a public field is missing from the codec (FightCodec.FIELDS).

Rodada 38: `python tools/gerar_codec_nucleo.py planejador` writes PlannerCodec.java the same way, for the planner's
types (a saved build in, its timeline out), which the browser's Build tab sends to the core.
"""
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLASSES = os.path.join(ROOT, 'nucleo', 'target', 'classes')
PLANNER = len(sys.argv) > 1 and sys.argv[1] == 'planejador'
CODEC = 'PlannerCodec' if PLANNER else 'FightCodec'
OUT = os.path.join(ROOT, 'nucleo', 'src', 'main', 'java', 'com', 'ornnplanner', 'nucleo', CODEC + '.java')

ROOTS = ['com.ornnplanner.arena.Arena$Input', 'com.ornnplanner.arena.ArenaModel$Action',
         'com.ornnplanner.arena.ArenaModel$Result', 'com.ornnplanner.arena.ArenaModel$RiftOptions',
         'com.ornnplanner.arena.ArenaModel$ObjectiveBuffs', 'com.ornnplanner.arena.ArenaModel$SafeZone',
         'com.ornnplanner.arena.ArenaModel$TeamPlan', 'com.ornnplanner.arena.ArenaModel$Guideline']
if PLANNER:
    ROOTS = ['com.ornnplanner.engine.BuildData$Build', 'com.ornnplanner.engine.Model$TimelineResult',
             'com.ornnplanner.engine.Model$ItemDef', 'com.ornnplanner.engine.Model$UnitProfile',
             'com.ornnplanner.engine.Model$ForgeTier', 'com.ornnplanner.arena.ArenaSetup$Scenario',
             # Rodada 38, step 5: the box's draft
             'com.ornnplanner.arena.draft.LiveGameModel$Game', 'com.ornnplanner.arena.draft.DraftModel$Champ',
             'com.ornnplanner.arena.draft.DraftModel$Meta', 'com.ornnplanner.arena.draft.DraftModel$Pick',
             'com.ornnplanner.arena.draft.DraftPrep$Suggestions', 'com.ornnplanner.arena.draft.DraftBook$Turn',
             # the item comparison in the browser
             'com.ornnplanner.arena.QuickCompare$Request', 'com.ornnplanner.arena.QuickCompare$DeltaRequest',
             'com.ornnplanner.arena.QuickCompare$Result', 'com.ornnplanner.arena.QuickCompare$Fit']
# written by hand in FightCodecBase (no public no-arg constructor, or an interface)
MANUAL = {'com.ornnplanner.arena.ai.Policy': 'Policy', 'com.ornnplanner.arena.fight.ItemEffect': 'ItemEffect'}
TREE = 'TREE'


def javap(cls):
    out = subprocess.check_output(['javap', '-public', '-cp', CLASSES, cls], text=True)
    fields = []
    ctor = False
    simple = cls.rsplit('.', 1)[1]
    for line in out.splitlines():
        line = line.strip()
        if '(' in line:
            if re.match(r'public [\w.$]+\(\)', line) and line.split('(')[0].split()[-1].replace('$', '.').endswith(simple.replace('$', '.')):
                ctor = True
            continue
        m = re.match(r'public (final )?([\w.$<>, \[\]?]+) (\w+);$', line)
        if not m or ' static ' in ' ' + line + ' ':
            continue
        if line.startswith('public static'):
            continue
        fields.append((m.group(3), m.group(2), bool(m.group(1))))
    return fields, ctor


_enums = {}


def is_enum(cls):
    """Rodada 38: an enum is written as its name (the timeline's reference scopes)."""
    if cls not in _enums:
        out = subprocess.check_output(['javap', '-public', '-cp', CLASSES, cls], text=True)
        _enums[cls] = 'extends java.lang.Enum<' in out
    return _enums[cls]


def split_args(s):
    out, depth, cur = [], 0, ''
    for c in s:
        if c == '<':
            depth += 1
        elif c == '>':
            depth -= 1
        if c == ',' and depth == 0:
            out.append(cur.strip())
            cur = ''
        else:
            cur += c
    out.append(cur.strip())
    return out


def jtype(t):
    """The Java source spelling of a javap type."""
    return t.replace('$', '.')


def method_name(cls):
    return re.sub(r'^com\.ornnplanner\.[\w.]*?\.(?=[A-Z])', '', cls).replace('$', '').replace('.', '')


known = {}
queue = list(ROOTS)


def need(t):
    if t.startswith('com.ornnplanner') and t not in MANUAL and t not in known and t not in queue:
        queue.append(t)


def enc(t, x, depth=0):
    v = 'v%d' % depth
    if t in ('double', 'int', 'boolean', 'java.lang.Double', 'java.lang.Integer', 'java.lang.Boolean', 'java.lang.String'):
        return x
    if t in ('long',):
        # the planner's ids are numbers on the screens (an item id is compared with ===): written as numbers there
        return '(Object) Long.valueOf(%s)' % x if PLANNER else 'String.valueOf(%s)' % x
    if t == 'java.lang.Long':
        return '(Object) %s' % x if PLANNER else 'lngText(%s)' % x
    if t == 'double[]':
        return 'dblList(%s)' % x
    if t == 'int[]':
        return 'intList(%s)' % x
    if t == 'double[][]':
        return 'list(%s == null ? null : java.util.Arrays.asList(%s), %s -> dblList(%s))' % (x, x, v, v)
    if t in ('java.lang.Object', 'java.util.Map<java.lang.String, java.lang.Object>',
             'java.util.List<java.util.Map<java.lang.String, java.lang.Object>>'):
        return x
    m = re.match(r'java\.util\.List<(.*)>$', t)
    if m:
        return 'list(%s, %s -> %s)' % (x, v, enc(m.group(1), v, depth + 1))
    m = re.match(r'java\.util\.Map<java\.lang\.String, (.*)>$', t)
    if m:
        return 'map(%s, %s -> %s)' % (x, v, enc(m.group(1), v, depth + 1))
    m = re.match(r'java\.util\.(?:Tree)?Map<java\.lang\.(Long|Integer), (.*)>$', t)
    if m:
        return 'keyedMap(%s, %s -> %s)' % (x, v, enc(m.group(2), v, depth + 1))
    m = re.match(r'java\.util\.Set<(.*)>$', t)
    if m:
        return 'list(%s == null ? null : new java.util.ArrayList<>(%s), %s -> %s)' % (x, x, v, enc(m.group(1), v, depth + 1))
    m = re.match(r'(com\.ornnplanner[\w.$]*)\[\]$', t)
    if m:
        # Rodada 38: an array of the core's objects (a scenario's side plans) is written as a list
        return 'list(%s == null ? null : java.util.Arrays.asList(%s), %s -> %s)' % (x, x, v, enc(m.group(1), v, depth + 1))
    if t in MANUAL:
        return 'enc%s(%s)' % (MANUAL[t], x)
    if t.startswith('com.ornnplanner') and is_enum(t):
        return '(%s == null ? null : %s.name())' % (x, x)
    if t.startswith('com.ornnplanner'):
        need(t)
        return 'enc%s(%s)' % (method_name(t), x)
    raise SystemExit('no encoding for ' + t)


def dec(t, x, depth=0):
    v = 'v%d' % depth
    simple = {'double': 'dbl', 'int': 'intv', 'boolean': 'bool', 'long': 'lng', 'java.lang.Double': 'dblOrNull',
              'java.lang.Integer': 'intOrNull', 'java.lang.Boolean': 'boolOrNull', 'java.lang.Long': 'lngOrNull',
              'java.lang.String': 'str', 'double[]': 'dblArray', 'int[]': 'intArray', 'double[][]': 'dblMatrix',
              'java.lang.Object': 'tree', 'java.util.Map<java.lang.String, java.lang.Object>': 'treeMap',
              'java.util.List<java.util.Map<java.lang.String, java.lang.Object>>': 'treeMaps'}
    if t in simple:
        return '%s(%s)' % (simple[t], x)
    m = re.match(r'java\.util\.List<(.*)>$', t)
    if m:
        return 'toList(%s, %s -> %s)' % (x, v, dec(m.group(1), v, depth + 1))
    m = re.match(r'java\.util\.Map<java\.lang\.String, (.*)>$', t)
    if m:
        return 'toMap(%s, %s -> %s)' % (x, v, dec(m.group(1), v, depth + 1))
    m = re.match(r'java\.util\.(Tree)?Map<java\.lang\.(Long|Integer), (.*)>$', t)
    if m:
        return '%s(%s, %s, %s -> %s)' % ('toKeyedTree' if m.group(1) else 'toKeyedMap', x,
                                        'true' if m.group(2) == 'Long' else 'false', v, dec(m.group(3), v, depth + 1))
    m = re.match(r'java\.util\.Set<(.*)>$', t)
    if m:
        return 'toSet(%s, %s -> %s)' % (x, v, dec(m.group(1), v, depth + 1))
    m = re.match(r'(com\.ornnplanner[\w.$]*)\[\]$', t)
    if m:
        return '(%s == null ? null : toList(%s, %s -> %s).toArray(new %s[0]))' % (
            x, x, v, dec(m.group(1), v, depth + 1), jtype(m.group(1)))
    if t in MANUAL:
        return 'dec%s(%s)' % (MANUAL[t], x)
    if t.startswith('com.ornnplanner') and is_enum(t):
        return '(%s == null ? null : %s.valueOf(String.valueOf(%s)))' % (x, jtype(t), x)
    if t.startswith('com.ornnplanner'):
        need(t)
        return 'dec%s(%s)' % (method_name(t), x)
    raise SystemExit('no decoding for ' + t)


body = []
fields_table = []
while queue:
    cls = queue.pop(0)
    fields, ctor = javap(cls)
    known[cls] = fields
    name = method_name(cls)
    jt = jtype(cls)
    fields_table.append('        FIELDS.put("%s", java.util.List.of(%s));' % (jt, ', '.join('"%s"' % f[0] for f in fields)))
    e = ['    public static Map<String, Object> enc%s(%s x) {' % (name, jt),
         '        if (x == null) {', '            return null;', '        }',
         '        Map<String, Object> m = new LinkedHashMap<>();']
    for f, t, final in fields:
        e.append('        m.put("%s", %s);' % (f, enc(t, 'x.' + f)))
    e += ['        return m;', '    }', '']
    d = ['    @SuppressWarnings("unchecked")',
         '    public static %s dec%s(Object o) {' % (jt, name),
         '        if (o == null) {', '            return null;', '        }',
         '        Map<String, Object> m = (Map<String, Object>) o;',
         '        %s x = new %s();' % (jt, jt)]
    for f, t, final in fields:
        if final and not re.match(r'java\.util\.(List|Map|Set)<', t):
            raise SystemExit('final field %s.%s: write it by hand' % (cls, f))
        d.append('        if (m.containsKey("%s")) {' % f)
        if final:
            # a final collection is filled in place (Rodada 38: the timeline's attribution)
            d.append('            x.%s.clear();' % f)
            d.append('            if (m.get("%s") != null) {' % f)
            d.append('                x.%s.%s(%s);' % (f, 'putAll' if t.startswith('java.util.Map') else 'addAll',
                                                    dec(t, 'm.get("%s")' % f)))
            d.append('            }')
        elif t == 'com.ornnplanner.arena.ai.Policy' and cls == 'com.ornnplanner.arena.Arena$Input':
            # the brains read the fighter's own priority list (not a copy): decoded after it, they get it back
            d.append('            x.%s = decPolicy(m.get("%s"), x.priority);' % (f, f))
        else:
            d.append('            x.%s = %s;' % (f, dec(t, 'm.get("%s")' % f)))
        d.append('        }')
    d += ['        return x;', '    }', '']
    body += e + d

src = '''package com.ornnplanner.nucleo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GENERATED by tools/gerar_codec_nucleo.py from the compiled classes' public fields: do not edit by hand.
 * The fight core's types as a plain tree (maps, lists, numbers, texts) and back; every field is written, null included,
 * so a read gives the same object (a missing field keeps its default).
 */
@SuppressWarnings({"unchecked", "rawtypes"})
public final class ''' + CODEC + ''' extends FightCodecBase {
    private ''' + CODEC + '''() {
    }

    /** The fields each type writes, for the test that fails when a public field is missing. */
    public static final Map<String, List<String>> FIELDS = new LinkedHashMap<>();

    static {
''' + '\n'.join(fields_table) + '''
    }

''' + '\n'.join(body).rstrip() + '\n}\n'
open(OUT, 'w', encoding='utf-8', newline='\n').write(src)
print('wrote', OUT, len(known), 'types')
