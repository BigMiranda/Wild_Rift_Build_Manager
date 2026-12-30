import test from 'node:test';
import assert from 'node:assert/strict';

const { analysisBoxes, barShape, cameraUrl, countdown, giveWay, onAir, screenOf, secondsLeft, layoutScene, newArea, readScene, snapBox, toRect } = await import('../src/obsScene.js');
const { alignObs, authOf, backTo, connectObs, readObs, undoAlign } = await import('../src/obsSocket.js');

const at = (list, id) => list.find((x) => x.id === id);
const inside = (b, w, h) => b.x >= 0 && b.y >= 0 && b.x + b.w <= w && b.y + b.h <= h;
const cross = (a, b) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;

test('jogo de celular na largura toda: letreiro em cima, build embaixo, sem cobrir o jogo', () => {
  const p = layoutScene(readScene({}));
  assert.equal(p.game.w, 1920);
  assert.ok(Math.abs(p.game.w / p.game.h - 2.17) < 0.01, 'a proporção do jogo nunca muda');
  for (const id of ['letreiro', 'build']) assert.equal(cross(at(p.blocks, id), p.game), false, id);
  assert.equal(at(p.blocks, 'mapa').over, true);
  assert.deepEqual([at(p.blocks, 'mapa').x, at(p.blocks, 'mapa').y], [p.game.x, p.game.y]);
});

test('todo formato, proporção e tela: nada sai da tela e o jogo não estica', () => {
  const livres = [newArea('Câmera', { id: 'camera' }), newArea('Chat', { id: 'chat', proporcao: 9 / 16, canto: 'cima-dir' })];
  for (const tela of [[1920, 1080], [1280, 720], [2560, 1080], [1080, 1920]]) {
    for (const modelo of ['cheio', 'coluna']) {
      for (const proporcao of [2.17, 2.22, 16 / 9, 4 / 3]) {
        for (const on of [true, false]) {
          const p = layoutScene(readScene({ tela, modelo, jogo: { proporcao }, letreiro: { on }, build: { on }, livres }));
          const name = JSON.stringify([tela, modelo, proporcao, on]);
          assert.ok(Math.abs(p.game.w / p.game.h - proporcao) < 0.02, name);
          for (const b of [p.game, ...p.areas, ...p.blocks]) assert.ok(inside(b, ...tela), `${name} ${b.id ?? 'jogo'} ${JSON.stringify(b)}`);
          for (const b of p.blocks) if (!b.over) assert.equal(cross(b, p.game), false, `${name} ${b.id}`);
          for (const b of p.blocks) if (b.id !== 'mapa') for (const a of p.areas) assert.equal(cross(b, a), false, `${name} ${b.id} por cima de ${a.id}`);
        }
      }
    }
  }
});

test('coluna: câmera em cima e a próxima decisão no resto, dos dois lados', () => {
  for (const lado of ['esquerda', 'direita']) {
    const p = layoutScene(readScene({ modelo: 'coluna', lado, livres: [newArea('Câmera', { id: 'camera' })] }));
    const cam = at(p.areas, 'camera');
    const d = at(p.blocks, 'decisao');
    assert.ok(cam.y + cam.h <= d.y);
    assert.equal(cross(cam, p.game), false);
    assert.equal(d.x < p.game.x, lado === 'direita');
  }
});

test('a câmera embaixo encosta na borda e a barra de baixo encolhe para o lado livre', () => {
  // a cena do usuário: build em cima, letreiro embaixo na largura toda, câmera quadrada
  const saved = (canto, on = true) => readScene({
    jogo: { proporcao: 2.17, rect: [0, 0.1028, 1, 0.8194] }, letreiro: { rect: [0, 0.9222, 1, 0.0778] }, build: { rect: [0, 0, 1, 0.1028] },
    livres: [newArea('Câmera', { id: 'camera', on, proporcao: 1, tamanho: 20, canto })],
  });
  const left = layoutScene(saved('baixo-esq'));
  const cam = at(left.areas, 'camera');
  assert.deepEqual([cam.x, cam.y, cam.w, cam.h], [0, 696, 384, 384]);
  const bar = at(left.blocks, 'letreiro');
  assert.deepEqual([bar.x, bar.w, bar.y, bar.h], [384, 1536, 996, 84]);
  assert.equal(bar.whole.w, 1920);
  assert.equal(at(left.blocks, 'build').w, 1920, 'a barra que ela não toca fica inteira');
  const right = at(layoutScene(saved('baixo-dir')).blocks, 'letreiro');
  assert.deepEqual([right.x, right.w], [0, 1536]);
  assert.equal(at(layoutScene(saved('baixo-esq', false)).blocks, 'letreiro').w, 1920, 'sem câmera, volta a ser inteira');
});

test('o que vai ao ar: sozinho pela etapa ou pelo celular, e a escolha à mão sempre vale', () => {
  const s = (ar, more = {}) => readScene({ ar, livres: [newArea('Câmera', { id: 'camera', proporcao: 1, tamanho: 20 })], ...more });
  const auto = s({ tela: 'auto' });
  assert.equal(readScene({}).ar.tela, 'auto');
  assert.deepEqual([onAir(auto, 'draft'), onAir(auto, 'carregamento'), onAir(auto, 'partida'), onAir(auto, null)], ['draft', 'draft', 'partida', 'partida']);
  assert.equal(onAir(s({ tela: 'auto' }, { draft: { carregamento: false } }), 'carregamento'), 'partida', 'quem quer ver o carregamento do jogo desliga');
  // a partida que acabou fica no ar até o usuário sair dela, mesmo com o próximo draft andando
  assert.deepEqual([onAir(auto, 'draft', { ligado: true, etapa: 'draft', analise: 8 }), onAir(s({ tela: 'pausa' }), 'draft', { analise: 8 })], ['analise', 'pausa']);
  // o celular manda na etapa enquanto a leitura está ligada
  const phone = (etapa, ligado = true) => onAir(auto, 'draft', { ligado, etapa });
  assert.deepEqual([phone('fora'), phone('draft'), phone('carregamento'), phone('partida'), phone(null), phone('fora', false)],
    ['fora', 'draft', 'draft', 'partida', 'draft', 'draft']);
  assert.deepEqual(['partida', 'draft', 'fora', 'pausa'].map((tela) => onAir(s({ tela }), 'draft', { ligado: true, etapa: 'fora' })), ['partida', 'draft', 'fora', 'pausa']);
  // a marca antiga ("mostrar o draft sozinho") vira o Automático
  const old = s({ tela: 'partida', antes: 'partida' }, { draft: { auto: true, camera: true } });
  assert.deepEqual([old.ar.tela, old.ar.antes, old.draft], ['auto', 'auto', { camera: true, estilo: 'lados', carregamento: true }]);
  assert.equal(readScene(readScene({ ar: { tela: 'partida' } })).ar.tela, 'partida');
  const seen = (scene) => screenOf(scene, layoutScene(scene), onAir(scene, 'partida'));
  const out = seen(s({ tela: 'fora' }));
  assert.deepEqual([out.game, out.blocks.map((b) => b.id).sort(), out.areas.length], [true, ['build', 'letreiro'], 1], 'sem o mapa coberto');
  const pause = seen(s({ tela: 'pausa' }));
  assert.deepEqual([pause.game, pause.blocks, pause.areas, pause.cover], [false, [], [], { x: 0, y: 0, w: 1920, h: 1080 }]);
  const beside = seen(s({ tela: 'pausa' }, { pausa: { camera: true } }));
  assert.deepEqual([beside.areas.length, beside.cover], [1, { x: 384, y: 0, w: 1536, h: 1080 }], 'com a câmera à vista, fica ao lado dela');
});

test('a contagem da pausa: segundos inteiros, zero quando acaba', () => {
  assert.deepEqual([secondsLeft(10_000, 0), secondsLeft(10_000, 9_001), secondsLeft(10_000, 10_000), secondsLeft(null, 5)], [10, 1, 0, 0]);
  assert.deepEqual([countdown(605), countdown(59), countdown(4500)], ['10:05', '0:59', '75:00']);
  assert.deepEqual([readScene({ pausa: { minutos: 999 } }).pausa.minutos, readScene({ ar: { tela: 'pausa', antes: 'pausa' } }).ar.antes], [180, 'auto']);
});

test('abrir espaço: o maior pedaço que sobra, sem afinar uma barra', () => {
  const bar = { x: 0, y: 1000, w: 1920, h: 80 };
  assert.deepEqual(giveWay(bar, [{ x: 500, y: 900, w: 300, h: 180 }]), { x: 800, y: 1000, w: 1120, h: 80 });
  assert.deepEqual(giveWay(bar, [{ x: 0, y: 800, w: 400, h: 208 }]), { x: 0, y: 1008, w: 1920, h: 72 }, 'encostou pouco: só baixa um pouco');
  assert.deepEqual(giveWay(bar, [{ x: 0, y: 0, w: 1920, h: 1080 }]), bar, 'sem sobra: fica como estava');
  assert.deepEqual(giveWay({ x: 0, y: 0, w: 400, h: 900 }, [{ x: 0, y: 0, w: 400, h: 300 }]), { x: 0, y: 300, w: 400, h: 600 });
});

test('a peça posta à mão fica onde foi posta e volta ao automático', () => {
  const s = readScene({});
  const box = { x: 100, y: 200, w: 400, h: 300 };
  const placed = readScene({ ...s, build: { ...s.build, rect: toRect(box, { x: 0, y: 0, w: 1920, h: 1080 }) } });
  const b = at(layoutScene(placed).blocks, 'build');
  assert.deepEqual([b.x, b.y, b.w, b.h, b.auto], [100, 200, 400, 300, false]);
  assert.equal(at(layoutScene(readScene({ ...placed, build: { on: true, rect: null } })).blocks, 'build').auto, true);
});

test('cena quebrada ou vazia vira a padrão', () => {
  for (const s of [null, {}, { tela: 'x', jogo: { proporcao: 'nada', rect: [1, 2] }, livres: 3, mapa: null }]) {
    const p = layoutScene(readScene(s));
    assert.equal(p.w, 1920);
    assert.equal(p.game.w, 1920);
  }
});

test('o ímã encosta nas linhas vizinhas e não deixa sair da tela', () => {
  const o = { W: 1920, H: 1080 };
  assert.deepEqual(snapBox({ x: 8, y: 500, w: 100, h: 100 }, 'tudo', [], o), { x: 0, y: 500, w: 100, h: 100 });
  assert.deepEqual(snapBox({ x: 1900, y: -50, w: 100, h: 100 }, 'tudo', [], o), { x: 1820, y: 0, w: 100, h: 100 });
  assert.equal(snapBox({ x: 100, y: 100, w: 297, h: 100 }, 'se', [{ x: 400, y: 0, w: 50, h: 50 }], o).w, 300);
});

test('a forma da peça da build segue a área', () => {
  assert.deepEqual([[1920, 111], [1498, 306], [300, 900], [900, 600]].map((x) => barShape(...x)), ['barra', 'largo', 'pe', 'plano']);
});

// ---------------------------------------------------------------- o OBS: um servidor de mentira que fala o obs-websocket 5
const SALT = 'lM1GncleQOaCu9lT1yeUZhFYnqhsLLP1G5lAGo3ixaI=';
const CHALLENGE = '+IxH4CnCiqpX1rM9scsNynZzbOe4KhDeYcTNS3PDaeY=';
const item = (sceneItemId, sourceName, w, h) => ({ sceneItemId, sourceName, sceneItemTransform: { sourceWidth: w, sourceHeight: h, width: w, height: h, cropLeft: 0, cropRight: 0, cropTop: 0, cropBottom: 0, positionX: 5, positionY: 6, rotation: 0, scaleX: 1.5, scaleY: 1.5, alignment: 5, boundsType: 'OBS_BOUNDS_NONE', boundsAlignment: 0, boundsWidth: 0, boundsHeight: 0 } });
function fakeObs(password) {
  const set = [];
  class Socket {
    constructor() { setTimeout(() => this.say(0, { rpcVersion: 1, authentication: password ? { salt: SALT, challenge: CHALLENGE } : undefined })); }
    say(op, d) { this.onmessage?.({ data: JSON.stringify({ op, d }) }); }
    close(code = 1000) { setTimeout(() => this.onclose?.({ code })); }
    async send(text) {
      const { op, d } = JSON.parse(text);
      if (op === 1) return password && d.authentication !== await authOf(password, SALT, CHALLENGE) ? this.close(4009) : this.say(2, {});
      const data = {
        GetVideoSettings: { baseWidth: 1920, baseHeight: 1080 },
        GetCurrentProgramScene: { sceneName: 'Ao vivo' },
        GetSceneItemList: { sceneItems: [item(3, 'Celular', 2400, 1080), item(4, 'Webcam', 1280, 720)] },
        SetSceneItemTransform: {},
      }[d.requestType];
      if (d.requestType === 'SetSceneItemTransform') set.push(d.requestData);
      return setTimeout(() => this.say(7, { requestId: d.requestId, requestStatus: { result: !!data, code: data ? 100 : 204 }, responseData: data }));
    }
  }
  return { Socket, set };
}

test('a senha do OBS vira a resposta que a documentação dele dá', async () => {
  assert.equal(await authOf('supersecretpassword', SALT, CHALLENGE), '1Ct943GAT+6YQUUX47Ia/ncufilbe6+oD6lY+5kaCu4=');
});

test('conecta, lê a cena no ar, alinha as fontes e desfaz', async () => {
  const { Socket, set } = fakeObs('segredo');
  await assert.rejects(connectObs('errada', { Socket }), /senha/);
  const obs = await connectObs('segredo', { Socket });
  const state = await readObs(obs);
  assert.deepEqual([state.scene, state.canvas, state.sources.map((s) => [s.name, s.w, s.h])], ['Ao vivo', [1920, 1080], [['Celular', 2400, 1080], ['Webcam', 1280, 720]]]);
  const moved = await alignObs(obs, state, [{ name: 'Celular', box: { x: 0, y: 84, w: 1920, h: 864 } }, { name: 'sumiu', box: { x: 0, y: 0, w: 1, h: 1 } }]);
  assert.equal(set.length, 1);
  assert.equal(set[0].sceneItemId, 3);
  const { positionY, boundsType, boundsWidth, boundsHeight } = set[0].sceneItemTransform;
  assert.deepEqual([positionY, boundsType, boundsWidth, boundsHeight], [84, 'OBS_BOUNDS_SCALE_INNER', 1920, 864]);
  await undoAlign(obs, moved);
  assert.deepEqual(set[1].sceneItemTransform, backTo(state.sources[0].transform));
  assert.equal('boundsWidth' in set[1].sceneItemTransform, false, 'o OBS recusa limite de tamanho zero');
  await assert.rejects(obs.call('Nada'), /204/);
});

test('o link da câmera: só https, o de enviar vira o de ver, mudo a não ser que peçam som', () => {
  assert.equal(cameraUrl('https://vdo.ninja/?push=abc'), 'https://vdo.ninja/?view=abc&cleanoutput=&cover=&noaudio=');
  assert.equal(cameraUrl('https://vdo.ninja/?view=abc&noaudio', true), 'https://vdo.ninja/?view=abc&cleanoutput=&cover=');
  for (const bad of ['', null, 'abc', 'http://vdo.ninja/?view=a', 'javascript:alert(1)', 'https://vdo.ninja/']) assert.equal(cameraUrl(bad), null, String(bad));
  assert.equal(cameraUrl('https://outra.camera/x'), 'https://outra.camera/x');
});

test('a câmera com link sobe para o canto direito no draft e na análise, e a faixa de baixo fica inteira', () => {
  const scene = (link) => readScene({ draft: { camera: true, estilo: 'campeonato' }, livres: [newArea('Câmera', { id: 'camera', proporcao: 16 / 9, tamanho: 20, canto: 'baixo-esq', link })] });
  const see = (s, k) => screenOf(s, layoutScene(s), k);
  const own = scene('https://vdo.ninja/?view=abc');
  const [cam] = see(own, 'draft').areas;
  assert.deepEqual([cam.x + cam.w, cam.y, cam.fixed], [1920, 0, true]);
  assert.equal(see(scene(''), 'draft').areas[0].fixed, undefined, 'sem link, quem põe a câmera é o OBS: ela não sai do lugar');
  const { areas, cover } = see(own, 'analise');
  const { main, side, strip } = analysisBoxes(cover, areas, true);
  assert.deepEqual([strip.x, strip.w, strip.y + strip.h], [0, 1920, 1080]);
  assert.deepEqual([main.x, main.w, main.h], [0, cam.x, strip.y]);
  assert.deepEqual([side.x, side.y, side.y + side.h], [cam.x, cam.h, strip.y]);
  assert.deepEqual(analysisBoxes(cover, [], false), { main: cover, side: null, strip: null });
});
