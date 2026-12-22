/* Simula el mando, el cambio de aplicación y el buzón HTTP de la misma TV. */
'use strict';
const assert = require('node:assert/strict'),
  vm = require('vm'),
  fs = require('fs'),
  path = require('path');
const html = fs.readFileSync(path.join(__dirname, '../tizen/orbita/index.html'), 'utf8');
const ids = Array.from(html.matchAll(/data-destino="(\w+)"/g), (m) => m[1]);
const labels = {
  home: 'brand-home',
  movie: 'nav-movie',
  animation: 'nav-animation',
  series: 'nav-series',
  ia: 'gpt-launcher'
};
assert.deepEqual(ids, Object.keys(labels));
const nodes = {},
  buttons = [],
  actions = [],
  confirmed = [],
  events = {},
  timers = [];
let pending = null,
  opened = 0,
  offline = false;
function el(id) {
  return nodes[id] || (nodes[id] = { hidden: false, style: {}, focus() {} });
}
ids.forEach((value) => {
  buttons.push({
    getAttribute() {
      return value;
    },
    textContent: value,
    focus() {}
  });
  el(labels[value]).onclick = () => {
    actions.push(value);
    el('nav-' + value).className = 'nav-item active';
    el('assistant-overlay').hidden = value !== 'ia';
  };
});
function context() {
  const listen = (key, fn) => (events[key] = fn);
  const env = {
    document: {
      hidden: false,
      getElementById: el,
      querySelector: el,
      querySelectorAll: () => buttons,
      addEventListener: listen
    },
    addEventListener: listen,
    localStorage: { getItem: () => 'tv' },
    console: { info() {}, warn() {} },
    innerWidth: 1280,
    innerHeight: 720,
    clearTimeout() {},
    setTimeout(fn) {
      timers.push(fn);
    },
    XMLHttpRequest: function () {
      this.open = (method, url) => {
        assert.equal(method, 'POST');
        this.url = url;
      };
      this.setRequestHeader = (k, v) => {
        assert.equal(k, 'X-API-Key');
        this.key = v;
      };
      this.send = () => {
        if (offline) return this.onerror();
        let dest = this.url.split('/').pop();
        this.status = 204;
        if (this.url.includes('/abrir/')) {
          assert.equal(this.key, '__ORBITA_KEY__');
          pending = dest;
        } else {
          assert.equal(this.key, 'tv');
          if (dest === 'recibir' && pending) {
            this.status = 200;
            this.responseText = JSON.stringify({ destination: pending });
            pending = null;
          }
          if (this.url.includes('/visible/')) confirmed.push(dest);
        }
        this.onload();
      };
    },
    tizen: {
      application: {
        launch(id, ok) {
          assert.equal(id, 'SergioFlx1.SergioFlix');
          assert.ok(pending);
          opened++;
          ok();
        }
      }
    }
  };
  env.window = env;
  return env;
}
function load(name) {
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '..', name), 'utf8'), context());
}
function press(keyCode) {
  events.keydown({ keyCode, preventDefault() {} });
}
load('tizen/orbita/inicio.js');
el('assistant-overlay').hidden = true;
el('home').hidden = true;
press(13);
load('tv/acceso-orbita.js');
assert.deepEqual(actions, []);
el('home').hidden = false;
timers.pop()();
events.visibilitychange();
for (let i = 1; i < ids.length; i++) {
  press(39);
  press(13);
  events.visibilitychange();
  events.pageshow();
}
assert.deepEqual(actions, ids);
assert.deepEqual(confirmed, ids);
pending = 'exit';
events.visibilitychange();
assert.deepEqual(actions, ids);
press(39);
assert.equal(buttons[0].className, 'active');
offline = true;
press(13);
assert.equal(opened, ids.length);
assert.match(el('message').textContent, /conectar/);
console.log('Órbita: cinco accesos, mando, cambio de app, vista confirmada y error de red correctos.');
