/* Dictado opcional del mando Samsung. El navegador gestiona el audio.
   No se registra el contenido ni se usa un resultado parcial como consulta. */
(function () {
  'use strict';
  var sesion = null, timer, aceptar, botones = [], indice = 0, frase = '', prefijo = '', base = '';
  var larga = false, campo = null;
  function el(id) { return document.getElementById(id); }
  function disponible() {
    return /[?&]voz=1(?:&|$)/.test(window.location.search || '') &&
      !!(window.SpeechRecognition || window.webkitSpeechRecognition);
  }
  function registrar(evento) {
    if (window.console && window.console.info) window.console.info('dictado.tv', evento);
  }
  function detener() {
    if (campo) {
      campo.blur(); campo.value = ''; campo.hidden = true; campo = null;
      el('assistant-modal').className = 'assistant-modal';
    }
    // Invalidar primero: algunos motores disparan onend dentro de abort().
    var anterior = sesion;
    sesion = null;
    window.clearTimeout(timer);
    if (anterior) try { anterior.abort(); } catch (e) { /* ya terminó */ }
  }
  function cerrar() {
    detener();
    larga = false; aceptar = null; botones = []; frase = ''; prefijo = ''; base = '';
    el('voice-copy').textContent = '';
    el('voice-actions').innerHTML = '';
    el('voice-panel').hidden = true;
  }
  function mensaje(titulo, detalle) {
    el('voice-title').textContent = titulo;
    el('voice-copy').className = detalle.length > 340 ? 'long' : '';
    el('voice-copy').textContent = detalle;
  }
  function enfocar(i) {
    if (!botones[i]) return;
    if (botones[indice]) botones[indice].className = '';
    indice = i;
    botones[i].className = 'focus';
    botones[i].focus();
  }
  function opcion(nombre, accion) {
    var boton = document.createElement('button');
    boton.type = 'button'; boton.textContent = nombre;
    boton.onclick = function () {
      if (botones.indexOf(boton) < 0 || !aceptar) return;
      if (accion === 'repetir' || accion === 'continuar') { iniciar(accion === 'continuar'); return; }
      var aplicar = aceptar, texto = frase;
      cerrar(); aplicar(accion, texto);
    };
    botones.push(boton);
    el('voice-actions').appendChild(boton);
  }
  function terminar(texto, error) {
    detener();
    // Confirmar el reemplazo solo si cabe y se recibió una frase final.
    var nueva = texto.replace(/^\s+|\s+$/g, '');
    var limite = el('assistant-input').maxLength || 800;
    if (nueva && base) nueva = base + ' ' + nueva;
    if (nueva.length > limite) { nueva = ''; error = 'largo'; }
    var conservar = nueva.length < 2;
    if (!conservar) { prefijo = base; frase = nueva; }
    registrar(conservar ? 'sin_resultado' : 'resultado');
    if (frase) {
      var avisoCorto = error === 'largo' ? 'No cabe la parte nueva. Conservé el texto.' : 'No se añadió texto. Inténtalo de nuevo.';
      mensaje(conservar ? avisoCorto : '¿Buscamos esto?', frase);
      opcion('Buscar', 'buscar');
      if (frase.length + 2 <= limite) opcion('Continuar', 'continuar');
    } else {
      var aviso = larga ? 'Mantén pulsado el micrófono mientras hablas y suéltalo al terminar.' :
        'No recibí una frase. Espera a ver «Habla ahora» antes de hablar.';
      if (error === 'largo') aviso = 'La frase es demasiado larga. Prueba con una más corta.';
      if (error === 'network') aviso = 'No se pudo conectar al servicio de voz.';
      if (error === 'not-allowed' || error === 'service-not-allowed' || error === 'language-not-supported')
        aviso = 'Este televisor no permite el dictado directo. Puedes usar el teclado.';
      mensaje('No se completó el dictado', aviso);
    }
    opcion(prefijo ? 'Repetir última parte' : 'Repetir', 'repetir');
    opcion(frase ? 'Editar' : 'Teclado', 'editar');
    enfocar(0);
  }
  function iniciar(continuar) {
    // Continuar añade al final. Repetir sustituye solo la última toma.
    base = continuar ? frase : prefijo;
    detener();
    botones = []; indice = 0;
    el('voice-panel').hidden = false;
    el('voice-actions').innerHTML = '';
    var pista = continuar ? 'Añade otra frase' : prefijo ? 'Repite solo la última parte' : '';
    // El teclado nativo recibe la frase entera en una sola inserción en el MU6100.
    // Mantener una toma separada evita perder el borrador si se cancela o no cabe.
    if (larga) {
      campo = el('voice-field');
      el('assistant-modal').className = 'assistant-modal native-voice';
      mensaje(pista || 'Mantén pulsado el micrófono mientras hablas',
        (pista ? 'Mantén pulsado el micrófono mientras hablas. ' : '') +
        'Suéltalo al terminar y elige Hecho en el teclado para revisar.');
      registrar('inicio_teclado');
      campo.value = ''; campo.hidden = false; campo.focus();
      return;
    }
    mensaje('Mantén pulsado el micrófono', (pista ? pista + '. ' : '') + 'Espera a que aparezca «Habla ahora».');
    registrar('inicio');
    try {
      var Motor = window.SpeechRecognition || window.webkitSpeechRecognition;
      var r = new Motor();
      sesion = r;
      // El MU6100 rechaza es-CL. es-MX admite el mando y entrega resultados finales.
      r.lang = 'es-MX'; r.continuous = false; r.interimResults = false; r.maxAlternatives = 1;
      r.onaudiostart = function () {
        if (sesion !== r) return;
        mensaje('Habla ahora', 'Suelta el micrófono al terminar.');
        window.clearTimeout(timer);
        timer = window.setTimeout(function () { if (sesion === r) terminar('', 'tiempo'); }, 60000);
      };
      r.onaudioend = function () {
        if (sesion === r) mensaje('Procesando tu voz…', 'Podrás revisar el texto antes de buscar.');
      };
      r.onresult = function (e) {
        if (sesion !== r) return;
        if (!e.results || !e.results.length) return;
        var partes = [];
        for (var i = 0; i < e.results.length; i++) {
          var resultado = e.results[i];
          if (!resultado || resultado.isFinal === false || !resultado[0]) return;
          partes.push(resultado[0].transcript || '');
        }
        terminar(partes.join(' '));
      };
      r.onerror = function (e) { if (sesion === r) terminar('', e.error); };
      r.onend = function () { if (sesion === r) terminar('', 'fin'); };
      timer = window.setTimeout(function () { if (sesion === r) terminar('', 'tiempo'); }, 25000);
      r.start();
    } catch (e) { terminar('', 'inicio'); }
  }
  window.VozTV = {
    disponible: disponible, cerrar: cerrar,
    abrir: function (aplicar, usarTeclado) { aceptar = aplicar; larga = !!usarTeclado; iniciar(); },
    escribiendo: function () { return !!campo; },
    revisar: function () { if (campo) terminar(campo.value); },
    tecla: function (codigo) {
      if (codigo === 37) enfocar(indice - 1);
      if (codigo === 39) enfocar(indice + 1);
      if (codigo === 13 && botones[indice]) botones[indice].onclick();
    }
  };
})();
