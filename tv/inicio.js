/* ES5. Mismo reloj en el paquete local y al navegar a /tv/. El fragmento
   nunca se envía al servidor y se retira para no afectar una recarga posterior. */
(function () {
  'use strict';
  var ahora = Date.now(), desde = ahora, parar = null;
  var entrada = /^#inicio=(\d{13})$/.exec(window.location.hash || '');
  if (entrada) {
    if (Number(entrada[1]) <= ahora) desde = Number(entrada[1]);
    try { window.history.replaceState(null, '', window.location.pathname + window.location.search); }
    catch (error) { /* Algunos Tizen restringen el historial. */ }
  }
  var marca = document.getElementById('inicio-marca');
  var quieto = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (!quieto && ahora - desde < 1500 && window.ConstelacionTV) {
    parar = window.ConstelacionTV(document.getElementById('constelacion'), 'home', desde, marca);
  }
  document.getElementById('brand').className = 'screen inicio';
  // Sin Canvas o con movimiento reducido, mantener la S fija también en la segunda página.
  window.InicioTV = { desde: parar ? desde : ahora - 1500, parar: parar };
})();
