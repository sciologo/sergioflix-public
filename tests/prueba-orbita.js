/* Las tres rutas de Órbita se prueban sin ejecutar apps ni contactar el servidor. */
'use strict';
var assert = require('assert'),
  vm = require('vm'),
  fs = require('fs'),
  path = require('path');
var nodes = {},
  events = {},
  timers = [],
  opened = [],
  request = null,
  clicks = 0;
function node(id) {
  if (!nodes[id]) nodes[id] = { style: {}, focus: function () {}, hidden: false };
  return nodes[id];
}
function listen(type, fn) {
  events[type] = fn;
}
var buttons = [node('sf'), node('yt'), node('ia')];
var context = {
  document: {
    getElementById: node,
    querySelector: node,
    querySelectorAll: function () {
      return buttons;
    },
    addEventListener: listen,
    hidden: false
  },
  console: { info: function () {}, warn: function () {} },
  innerWidth: 1920,
  innerHeight: 1080,
  addEventListener: listen,
  sessionStorage: {
    getItem: function () {
      return null;
    },
    setItem: function () {}
  },
  setTimeout: function (fn) {
    timers.push(fn);
    return timers.length;
  },
  clearTimeout: function () {},
  tizen: {
    ApplicationControlData: function (key, value) {
      this.key = key;
      this.value = value;
    },
    ApplicationControl: function (op, uri, mime, category, data) {
      this.data = data;
    },
    application: {
      launch: function (id, ok) {
        opened.push(id);
        ok();
      },
      launchAppControl: function (control, id, ok) {
        opened.push(id);
        request = { callerAppId: 'OrbitaTV01.Orbita', appControl: control };
        ok();
      },
      getCurrentApplication: function () {
        return {
          getRequestedAppControl: function () {
            return request;
          }
        };
      }
    }
  }
};
context.window = context;
function load(name) {
  vm.runInNewContext(fs.readFileSync(path.join(__dirname, '..', name), 'utf8'), context);
}
function press(k) {
  events.keydown({ keyCode: k, preventDefault: function () {} });
}
load('tizen/orbita/inicio.js');
assert.strictEqual(buttons[0].className, 'active');
[13, 39, 13, 39, 13, 39].forEach(press);
assert.strictEqual(buttons[0].className, 'active');
assert.deepStrictEqual(opened, [
  'SergioFlx1.SergioFlix',
  '9Ur5IzDKqV.TizenYouTube',
  'SergioFlx1.SergioFlix'
]);
assert.strictEqual(request.appControl.data[0].key, 'orbita.ia');
node('home').hidden = true;
node('gpt-launcher').onclick = function () {
  clicks++;
};
load('tv/acceso-orbita.js');
assert.strictEqual(clicks, 0);
node('home').hidden = false;
timers.pop()();
assert.strictEqual(clicks, 1);
events.appcontrol();
events.visibilitychange();
assert.strictEqual(clicks, 1);
request.appControl.data[0].value = [String(Date.now() - 60000)];
events.appcontrol();
assert.strictEqual(clicks, 1);
request.callerAppId = 'otra.app';
request.appControl.data[0].value = [String(Date.now() - 1000)];
events.appcontrol();
assert.strictEqual(clicks, 1);
request.callerAppId = 'OrbitaTV01.Orbita';
events.appcontrol();
assert.strictEqual(clicks, 2);
console.log('Órbita: navegación, tres accesos y recepción única de la petición IA correctas.');
