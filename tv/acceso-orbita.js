/* El lanzador y el catálogo viven en procesos distintos en la TV.
   Preguntar solo al entrar o volver a la aplicación, nunca en un bucle de red. */
(function () {
  'use strict';
  var destinations = {
    home: 'brand-home',
    movie: 'nav-movie',
    animation: 'nav-animation',
    series: 'nav-series',
    ia: 'gpt-launcher'
  };
  var waiting = false,
    retry = false,
    sequence = 0;
  function el(id) {
    return document.getElementById(id);
  }
  function post(path, done) {
    var key;
    try {
      key = localStorage.getItem('sergioflix.key');
    } catch (error) {
      return done(null);
    }
    if (!key) return done(null);
    var xhr = new XMLHttpRequest();
    xhr.open('POST', '/api/orbita/' + path, true);
    xhr.setRequestHeader('X-API-Key', key);
    xhr.timeout = 4500;
    xhr.onload = function () {
      var data = null;
      if (xhr.status === 200)
        try {
          data = JSON.parse(xhr.responseText);
        } catch (error) {
          /* Sin destino. */
        }
      done(data);
    };
    xhr.onerror = xhr.ontimeout = function () {
      done(null);
    };
    xhr.send();
  }
  function navigate(dest) {
    if (!Object.prototype.hasOwnProperty.call(destinations, dest)) return;
    var token = ++sequence,
      limit = Date.now() + 30000;
    function active() {
      if (dest === 'ia') return el('assistant-overlay') && !el('assistant-overlay').hidden;
      var tab = el('nav-' + dest);
      return tab && /\bactive\b/.test(tab.className) && !el('home').hidden;
    }
    function confirm() {
      if (token !== sequence || document.hidden || Date.now() > limit) return;
      if (active()) {
        post('visible/' + dest, function () {});
        return;
      }
      setTimeout(confirm, 200);
    }
    function open() {
      if (token !== sequence || Date.now() > limit) return;
      var home = el('home'),
        button = el(destinations[dest]);
      if (!home || !button) return;
      if (document.hidden || home.hidden || !button.onclick) {
        // No interrumpir una película ni el emparejamiento.
        if (!document.hidden && home.hidden && el('brand') && el('brand').hidden) return;
        setTimeout(open, 120);
        return;
      }
      if (el('assistant-overlay') && !el('assistant-overlay').hidden && dest !== 'ia') {
        var close = el('ia-close');
        if (!close || !close.onclick) return;
        close.onclick();
      }
      if (!active() || dest !== 'ia') button.onclick();
      confirm();
    }
    open();
  }
  function receive() {
    if (document.hidden) return;
    if (waiting) {
      retry = true;
      return;
    }
    waiting = true;
    post('recibir', function (result) {
      waiting = false;
      if (result && result.destination) navigate(result.destination);
      if (retry) {
        retry = false;
        receive();
      }
    });
  }
  document.addEventListener('visibilitychange', receive, false);
  window.addEventListener('pageshow', receive, false);
  window.addEventListener(
    'focus',
    function (event) {
      if (event.target === window) receive();
    },
    false
  );
  receive();
})();
