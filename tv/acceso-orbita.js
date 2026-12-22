/* Entrada opcional de Órbita en Tizen. No acepta enlaces, consultas ni mandatos arbitrarios. */
(function () {
  'use strict';
  var api = window.tizen && window.tizen.application;
  if (!api || !api.getCurrentApplication) return;
  var last = '',
    timer,
    storage = 'orbita.ultimaIA';
  try {
    last = sessionStorage.getItem(storage) || '';
  } catch (error) {
    /* Memoria de la página. */
  }

  function receive() {
    var request;
    try {
      request = api.getCurrentApplication().getRequestedAppControl();
    } catch (error) {
      return;
    }
    if (!request || (request.callerAppId && request.callerAppId !== 'OrbitaTV01.Orbita')) return;
    var control = request.appControl,
      entries = control && control.data;
    if (!entries || entries.length !== 1 || entries[0].key !== 'orbita.ia') return;
    var stamp = entries[0].value && entries[0].value[0];
    if (!/^[0-9]{13}$/.test(stamp) || stamp === last || Math.abs(Date.now() - Number(stamp)) > 30000)
      return;
    last = stamp;
    try {
      sessionStorage.setItem(storage, last);
    } catch (error) {
      /* Memoria de la página. */
    }
    clearTimeout(timer);
    // En arranque frío, esperar al catálogo. El emparejamiento conserva siempre la prioridad.
    function open() {
      var home = document.getElementById('home'),
        button = document.getElementById('gpt-launcher');
      if (Math.abs(Date.now() - Number(stamp)) > 30000) return;
      if (!document.hidden && home && !home.hidden && button && button.onclick) {
        button.onclick();
        return;
      }
      timer = setTimeout(open, 150);
    }
    open();
  }
  window.addEventListener('appcontrol', receive, false);
  document.addEventListener(
    'visibilitychange',
    function () {
      if (!document.hidden) receive();
    },
    false
  );
  receive();
})();
