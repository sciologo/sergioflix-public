/* Mando y apertura de aplicaciones locales. La portada no necesita el servidor. */
(function () {
  'use strict';
  var scene = document.querySelector('main'),
    buttons = document.querySelectorAll('button'),
    message = document.getElementById('message');
  var index = 0,
    opening = false,
    notice,
    version = 0;
  var sergio = 'SergioFlx1.SergioFlix';

  function fit() {
    var s = Math.min(window.innerWidth / 1600, window.innerHeight / 900);
    var transform =
      'translate(' +
      (window.innerWidth - 1600 * s) / 2 +
      'px,' +
      (window.innerHeight - 900 * s) / 2 +
      'px) scale(' +
      s +
      ')';
    scene.style.webkitTransform = scene.style.transform = transform;
  }
  function select(i) {
    index = (i + buttons.length) % buttons.length;
    for (var k = 0; k < buttons.length; k++) {
      buttons[k].className = k === index ? 'active' : '';
      buttons[k].tabIndex = k === index ? 0 : -1;
    }
    buttons[index].focus();
  }
  function tell(text) {
    clearTimeout(notice);
    message.className = text ? 'show' : '';
    message.textContent = text;
    if (text)
      notice = setTimeout(function () {
        tell('');
      }, 4800);
  }
  function open(i) {
    if (opening) return;
    select(i);
    opening = true;
    var current = ++version,
      destination = buttons[i].getAttribute('data-destino');
    var api = window.tizen,
      app = api && api.application;
    function finish(err) {
      if (current !== version) return;
      opening = false;
      version++;
      if (err) {
        tell('No se pudo abrir SergioFlix. Comprueba la instalación.');
        console.warn('Órbita: apertura fallida', i, err.name);
      } else tell('');
    }
    if (!app) {
      finish({ name: 'Tizen no disponible' });
      return;
    }
    console.info('Órbita: selección', i);
    tell('Abriendo ' + buttons[i].textContent.trim() + '…');
    setTimeout(function () {
      finish({ name: 'Tiempo agotado' });
    }, 7000);
    // Esperar la confirmación del PC antes de pasar al catálogo, incluso si ya estaba abierto.
    var xhr = new XMLHttpRequest();
    function unavailable() {
      if (current !== version) return;
      opening = false;
      version++;
      tell('No se pudo conectar con SergioFlix. Comprueba el PC y vuelve a intentarlo.');
      console.warn('Órbita: destino sin confirmar', destination, xhr.status);
    }
    xhr.onerror = xhr.ontimeout = unavailable;
    xhr.onload = function () {
      if (current !== version) return;
      if (xhr.status !== 204) {
        unavailable();
        return;
      }
      try {
        app.launch(
          sergio,
          function () {
            finish();
          },
          finish
        );
      } catch (error) {
        finish(error);
      }
    };
    try {
      xhr.open('POST', 'http://127.0.0.1:8765/api/orbita/abrir/' + destination, true);
      xhr.setRequestHeader('X-API-Key', '__ORBITA_KEY__');
      xhr.timeout = 5000;
      xhr.send();
    } catch (error) {
      unavailable();
    }
  }
  function exit() {
    if (window.tizen && window.tizen.application) window.tizen.application.getCurrentApplication().exit();
  }
  for (var i = 0; i < buttons.length; i++)
    (function (n) {
      buttons[n].onclick = function () {
        open(n);
      };
    })(i);
  document.addEventListener(
    'keydown',
    function (e) {
      var code = e.keyCode;
      if (code === 10009 || code === 461) exit();
      else if (code === 13) {
        if (!e.repeat) open(index);
      } else if (code >= 37 && code <= 40) {
        if (!opening) {
          tell('');
          select(index + (code < 39 ? -1 : 1));
        }
      } else return;
      e.preventDefault();
    },
    false
  );
  document.addEventListener(
    'tizenhwkey',
    function (e) {
      if (e.keyName === 'back') exit();
    },
    false
  );
  document.addEventListener(
    'visibilitychange',
    function () {
      version++;
      opening = false;
      tell('');
      if (!document.hidden) {
        fit();
        select(index);
      }
    },
    false
  );
  window.addEventListener('resize', fit, false);
  fit();
  select(0);
})();
