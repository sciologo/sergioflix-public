/* Arranque de la aplicación de televisor.

   El flujo habitual espera a que la videoteca responda y lleva la pantalla allí.
   La comprobación se hace cargando una imagen del propio servicio: una imagen no está
   sujeta a las reglas entre orígenes ni a la parte estricta de la política de contenido,
   así que funciona igual en el Tizen 3 del televisor de 2017 y en el Tizen 6 del de 2021.

   Que el arranque sea local y la interfaz remota tiene dos ventajas: si el equipo está
   apagado se puede decir con todas las letras en vez de mostrar un error del sistema, y
   cada mejora de la interfaz llega al televisor sin volver a instalar nada. */
(function () {
  'use strict';
  var BASE = 'http://127.0.0.1:8765';          // la copia local se prepara desde .env antes de empaquetar
  var JUEGOS = false;                         // se activa al preparar el paquete para la TV
  var intentos = 0, intento = 0, esperando = false, proximo = null;
  var opciones = document.getElementById('opciones');
  var videoteca = document.getElementById('videoteca');
  var juegos = document.getElementById('juegos');
  var abriendoJuegos = false;

  function el(id) { return document.getElementById(id); }

  function probar() {
    if (esperando) return;
    esperando = true;
    intentos++;
    el('brand-note').textContent = 'Conectando con tu videoteca…';
    el('donde').hidden = true;
    var actual = ++intento, terminado = false, senal = new Image();
    el('reintentar').textContent = intentos > 1 ? 'Comprobando…' : 'Reintentar';
    function completar(ok) {
      if (terminado || actual !== intento) return;
      terminado = true; esperando = false;
      if (ok) {
        el('reintentar').hidden = true;
        // Sin espera artificial. El PC continúa el mismo dibujo aunque el ping sea inmediato.
        var inicio = window.InicioTV ? '#inicio=' + window.InicioTV.desde : '';
        window.location.replace(BASE + '/tv/' + inicio);
        return;
      }
      el('brand-note').textContent = 'No encuentro el PC de la videoteca. Enciéndelo y pulsa Reintentar.';
      el('donde').textContent = BASE;
      el('donde').hidden = false;
      el('reintentar').textContent = 'Reintentar'; el('reintentar').hidden = false;
      proximo = window.setTimeout(probar, 5000);
    }
    senal.onload = function () { completar(true); };
    senal.onerror = function () { completar(false); };
    window.setTimeout(function () { completar(false); }, 4000);
    senal.src = BASE + '/tv/ping.png?' + new Date().getTime();
  }

  function reintentar() {
    if (proximo) window.clearTimeout(proximo);
    intento++; esperando = false;
    el('reintentar').textContent = 'Comprobando…';
    probar();
  }

  function mostrarOpciones() {
    if (proximo) window.clearTimeout(proximo);
    proximo = null;
    intento++; esperando = false;
    el('reintentar').hidden = el('donde').hidden = true;
    el('brand-note').textContent = 'Elige qué quieres abrir.';
    opciones.hidden = false;
    videoteca.focus();
  }

  function abrirJuegos() {
    if (abriendoJuegos) return;
    abriendoJuegos = true;
    el('brand-note').textContent = 'Abriendo Juegos…';
    function terminar(error) {
      abriendoJuegos = false;
      if (opciones.hidden) return;
      el('brand-note').textContent = error
        ? 'No se pudo abrir Juegos. Comprueba que Moonlight esté instalado en esta TV.'
        : 'Elige qué quieres abrir.';
      if (error) window.console.warn('No se pudo abrir Moonlight:', error.name);
    }
    // El arranque empaquetado puede invocar la API de Tizen. La página /tv/ se sirve por HTTP.
    try {
      var control = new window.tizen.ApplicationControl('http://tizen.org/appcontrol/operation/default');
      window.tizen.application.launchAppControl(control, 'MoonLightS.MoonlightWasm', terminar, terminar);
    } catch (error) {
      terminar(error);
    }
  }

  videoteca.onclick = function () {
    opciones.hidden = true;
    el('donde').hidden = false;
    reintentar();
  };
  juegos.onclick = abrirJuegos;
  el('reintentar').onclick = reintentar;

  /* Samsung envía flechas, OK y Volver como eventos de teclado. */
  document.addEventListener('keydown', function (event) {
    if (!opciones.hidden) {
      if (event.keyCode === 37 || event.keyCode === 39) {
        (event.keyCode === 37 ? videoteca : juegos).focus();
        event.preventDefault(); return;
      }
      if (event.keyCode === 13) {
        if (!event.repeat) (document.activeElement === juegos ? juegos : videoteca).click();
        event.preventDefault(); return;
      }
    }
    if (event.keyCode === 13 && !el('reintentar').hidden) {
      reintentar(); event.preventDefault(); return;
    }
    if (event.keyCode === 10009 || event.keyCode === 461) {
      if (JUEGOS && opciones.hidden) {
        mostrarOpciones(); event.preventDefault(); return;
      }
      try { window.tizen.application.getCurrentApplication().exit(); } catch (error) { /* fuera de Tizen */ }
    }
  }, false);

  el('donde').textContent = BASE;
  if (JUEGOS) mostrarOpciones();
  else probar();
})();
