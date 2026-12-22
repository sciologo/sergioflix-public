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
  var sergio = 'SergioFlx1.SergioFlix',
    youtube = '9Ur5IzDKqV.TizenYouTube';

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
      target = i === 1 ? youtube : sergio;
    var api = window.tizen,
      app = api && api.application;
    function finish(err) {
      if (current !== version) return;
      opening = false;
      version++;
      if (err) {
        tell(
          i === 1
            ? 'No se pudo abrir YouTube. Revisa si está instalado.'
            : 'No se pudo abrir SergioFlix. Comprueba la instalación.'
        );
        console.warn('Órbita: apertura fallida', i, err.name);
      } else tell('');
    }
    if (!app) {
      finish({ name: 'Tizen no disponible' });
      return;
    }
    console.info('Órbita: selección', i);
    tell(['Abriendo SergioFlix…', 'Abriendo YouTube…', 'Abriendo la búsqueda con IA…'][i]);
    setTimeout(function () {
      finish({ name: 'Tiempo agotado' });
    }, 7000);
    try {
      if (i === 2) {
        // El sello distingue esta petición de una reanudación posterior del mismo proceso.
        var data = new api.ApplicationControlData('orbita.ia', [String(Date.now())]);
        var control = new api.ApplicationControl(
          'http://tizen.org/appcontrol/operation/default',
          null,
          null,
          null,
          [data]
        );
        app.launchAppControl(
          control,
          sergio,
          function () {
            finish();
          },
          finish
        );
      } else
        app.launch(
          target,
          function () {
            finish();
          },
          finish
        );
    } catch (error) {
      finish(error);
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
