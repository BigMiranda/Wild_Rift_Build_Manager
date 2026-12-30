import test from 'node:test';
import assert from 'node:assert/strict';

const { boxOf, emptyBoxes, fitScene, placePieces, readPicture, sortSources, trimBlack } = await import('../src/obsFit.js');
const { layoutScene, newArea, readScene } = await import('../src/obsScene.js');
const { addPage, connectObs, readObs } = await import('../src/obsSocket.js');

const cross = (a, b) => a.x < b.x + b.w - 2 && b.x < a.x + a.w - 2 && a.y < b.y + b.h - 2 && b.y < a.y + a.h - 2;
const W = 1920;
const H = 1080;
const source = (name, kind, x, y, w, h, more = {}) => ({ name, kind, on: true, transform: { positionX: x, positionY: y, width: w, height: h, alignment: 5, boundsType: 'OBS_BOUNDS_NONE' }, ...more });
const state = (...sources) => ({ canvas: [W, H], scene: 'Cena', sources });

test('onde a fonte está desenhada: alinhamento e limite de tamanho do OBS', () => {
  assert.deepEqual(boxOf({ positionX: 10, positionY: 20, width: 100, height: 50, alignment: 5, boundsType: 'OBS_BOUNDS_NONE' }), { x: 10, y: 20, w: 100, h: 50 });
  assert.deepEqual(boxOf({ positionX: 960, positionY: 540, width: 200, height: 100, alignment: 0 }), { x: 860, y: 490, w: 200, h: 100 });
  // cabe no limite, centrado: sobra faixa em cima e embaixo
  assert.deepEqual(boxOf({ positionX: 0, positionY: 0, width: 1920, height: 864, alignment: 5, boundsType: 'OBS_BOUNDS_SCALE_INNER', boundsAlignment: 0, boundsWidth: 1920, boundsHeight: 1080 }), { x: 0, y: 108, w: 1920, h: 864 });
});

test('quem é o jogo, o que fica à vista e o que não conta', () => {
  const s = state(source('Fundo', 'image_source', 0, 0, W, H), source('Celular', 'window_capture', 0, 100, 1920, 864), source('Webcam', 'dshow_input', 0, 700, 380, 380),
    source('Som', 'wasapi_output_capture', 0, 0, 0, 0), source('Escondida', 'window_capture', 0, 0, W, H, { on: false }), source('Forja', 'browser_source', 0, 0, W, H, { ours: true }));
  const got = sortSources(s);
  assert.equal(got.game.name, 'Celular');
  assert.deepEqual([got.areas.map((a) => a.name), got.areas[0].camera, got.back.map((b) => b.name)], [['Webcam'], true, ['Fundo']]);
  assert.equal(sortSources(s, 'Webcam').game.name, 'Webcam', 'a fonte que o usuário já disse ser o jogo');
  assert.equal(sortSources(state(source('Placa de captura', 'dshow_input', 0, 0, W, 900))).game.name, 'Placa de captura');
  assert.equal(sortSources(state()).game, null);
});

test('os espaços vazios em volta do jogo e da câmera', () => {
  const boxes = emptyBoxes([{ x: 0, y: 100, w: 1920, h: 864 }, { x: 0, y: 700, w: 380, h: 380 }], W, H);
  assert.deepEqual(boxes, [{ x: 0, y: 0, w: 1920, h: 100 }, { x: 380, y: 964, w: 1540, h: 116 }]);
  assert.deepEqual(emptyBoxes([{ x: 0, y: 0, w: W, h: H }], W, H), []);
});

test('nada nosso cobre o jogo nem as outras fontes, em toda cena', () => {
  const games = [[0, 100, 1920, 864], [0, 0, 1920, 885], [0, 195, 1920, 885], [0, 0, 1500, 691], [420, 0, 1500, 1080], [240, 135, 1440, 810], [0, 0, 1920, 1080]];
  const cams = [null, [0, 700, 380, 380], [1540, 0, 380, 214], [1500, 700, 420, 380]];
  for (const g of games) for (const c of cams) {
    const s = state(source('Jogo', 'game_capture', ...g), ...(c ? [source('Webcam', 'dshow_input', ...c)] : []));
    const found = { canvas: s.canvas, ...sortSources(s) };
    const { patch, without } = fitScene(readScene({}), found);
    const scene = readScene({ ...readScene({}), ...patch });
    const p = layoutScene(scene);
    const name = JSON.stringify([g, c]);
    assert.ok(Math.abs(p.game.x - g[0]) <= 1 && Math.abs(p.game.w - g[2]) <= 1, name);
    const ours = p.blocks.filter((b) => b.id !== 'mapa');
    for (const b of ours) {
      assert.equal(cross(b, p.game), false, `${name} ${b.id} sobre o jogo`);
      for (const a of p.areas) assert.equal(cross(b, a), false, `${name} ${b.id} sobre ${a.nome ?? a.id}`);
      for (const o of ours) if (o !== b) assert.equal(cross(b, o), false, `${name} ${b.id} sobre ${o.id}`);
    }
    assert.equal(without.length > 0, ['letreiro', 'build'].some((k) => !ours.some((b) => b.id === k)), name);
  }
});

test('duas faixas: a build na maior; uma só, dividida; e o que está desligado cede o lugar', () => {
  const two = placePieces([{ x: 0, y: 70, w: 1920, h: 885 }], W, H);
  assert.deepEqual([two.build, two.letreiro], [{ x: 0, y: 955, w: 1920, h: 125 }, { x: 0, y: 0, w: 1920, h: 70 }]);
  const one = placePieces([{ x: 0, y: 0, w: 1920, h: 885 }], W, H);
  assert.equal(one.build.y, 885);
  assert.equal(one.letreiro.y + one.letreiro.h, H, 'o letreiro na borda');
  assert.equal(placePieces([{ x: 0, y: 0, w: 1920, h: 885 }], W, H, { letreiro: false, build: true }).build.h, 195);
  const column = placePieces([{ x: 0, y: 0, w: 1400, h: 1080 }], W, H);
  assert.ok(column.decisao && column.build && !column.letreiro && column.decisao.y < column.build.y);
});

test('a câmera que já existia continua sendo ela, e o que sumiu do OBS só se apaga', () => {
  const scene = readScene({ livres: [newArea('Minha câmera', { id: 'camera', on: true }), newArea('Chat', { id: 'chat', on: true, fonte: 'Chat antigo' })] });
  const { patch } = fitScene(scene, { canvas: [W, H], ...sortSources(state(source('Jogo', 'game_capture', 0, 100, 1920, 864), source('Webcam', 'dshow_input', 0, 700, 380, 380))) });
  assert.deepEqual(patch.livres.map((a) => [a.id, a.nome, a.fonte, a.on]), [['camera', 'Minha câmera', 'Webcam', true], ['chat', 'Chat', 'Chat antigo', false]]);
});

/** Uma imagem pequena: preto, com caixas de cor (e um buraco preto dentro do jogo). */
function picture(w, h, boxes) {
  const data = new Uint8ClampedArray(w * h * 4);
  for (const [x, y, bw, bh, v] of boxes) for (let r = y; r < y + bh; r++) for (let c = x; c < x + bw; c++) data.fill(v, 4 * (r * w + c), 4 * (r * w + c) + 3);
  return { width: w, height: h, data };
}

test('só com uma imagem da cena: o preto da borda é vazio, o de dentro do jogo não', () => {
  const px = picture(480, 270, [[0, 25, 480, 216, 120], [200, 100, 60, 60, 0], [0, 241, 95, 29, 90]]);
  const got = readPicture(px, [W, H]);
  assert.ok(Math.abs(got.game.y - 100) <= 12 && Math.abs(got.game.h - 864) <= 24 && got.game.w === W, JSON.stringify(got.game));
  assert.equal(got.areas.length, 1, 'o pedaço da câmera fora do jogo');
  assert.deepEqual(fitScene(readScene({}), got).patch.livres.map((a) => [a.id, a.nome, a.fonte, a.on]), [['camera', 'Câmera', null, true]]);
  assert.equal(readPicture(picture(480, 270, []), [W, H]), null);
});

test('faixas pretas da própria fonte saem do jogo; uma tela escura não engana', () => {
  const box = { x: 0, y: 0, w: 1920, h: 1080, name: 'Celular' };
  assert.deepEqual(trimBlack(picture(480, 270, [[0, 27, 480, 216, 80]]), box), { ...box, y: 108, h: 864 });
  assert.deepEqual(trimBlack(picture(480, 270, [[200, 100, 40, 40, 80]]), box), box);
});

test('lê o OBS de baixo para cima, reconhece a página da Forja e cria a fonte', async () => {
  const made = [];
  class Socket {
    constructor() { setTimeout(() => this.say(0, { rpcVersion: 1 })); }
    say(op, d) { this.onmessage?.({ data: JSON.stringify({ op, d }) }); }
    close() { setTimeout(() => this.onclose?.({ code: 1000 })); }
    send(text) {
      const { op, d } = JSON.parse(text);
      if (op === 1) { this.say(2, {}); return; }
      if (d.requestType === 'CreateInput') made.push(d.requestData);
      const t = source('', '', 0, 0, 100, 100).transform;
      const data = {
        GetVideoSettings: { baseWidth: W, baseHeight: H }, GetCurrentProgramScene: { sceneName: 'Cena' }, CreateInput: {},
        GetInputList: { inputs: [{ inputName: 'Forja' }] },
        GetInputSettings: { inputSettings: { url: d.requestData?.inputName === 'Placar' ? 'http://localhost:8080/#/obs/cena' : 'https://exemplo.test/chat' } },
        GetSceneItemList: { sceneItems: [
          { sceneItemId: 2, sceneItemIndex: 2, sourceName: 'Placar', inputKind: 'browser_source', sceneItemEnabled: true, sceneItemTransform: t },
          { sceneItemId: 1, sceneItemIndex: 0, sourceName: 'Celular', inputKind: 'window_capture', sceneItemEnabled: true, sceneItemTransform: t },
          { sceneItemId: 3, sceneItemIndex: 1, sourceName: 'Chat', inputKind: 'browser_source', sceneItemEnabled: false, sceneItemTransform: t }] },
      }[d.requestType];
      setTimeout(() => this.say(7, { requestId: d.requestId, requestStatus: { result: true, code: 100 }, responseData: data }));
    }
  }
  const obs = await connectObs('', { Socket });
  const got = await readObs(obs);
  assert.deepEqual(got.sources.map((s) => [s.name, s.on, s.ours]), [['Celular', true, false], ['Chat', false, false], ['Placar', true, true]]);
  assert.equal(await addPage(obs, got, 'http://localhost:8080/#/obs/cena'), 'Forja 2');
  assert.deepEqual(made[0].inputSettings, { url: 'http://localhost:8080/#/obs/cena', width: W, height: H });
});
