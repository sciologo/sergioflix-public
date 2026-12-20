/* El teclado del televisor admite escritura y, si dispone de micrófono, dictado.
   Solo Buscar envía el texto. Hasta entonces se mantiene separado de la consulta anterior. */
(function () {
  'use strict';
  var campo = null, aceptar, ajustar, botones = [], indice = 0, frase = '', prefijo = '', base = '';
  function el(id) { return document.getElementById(id); }
  function registrar(evento) {
    if (window.console && window.console.info) window.console.info('dictado.tv', evento);
  }
  function detener() {
    if (campo) {
      campo.blur(); campo.value = ''; campo.hidden = true; campo = null;
      el('assistant-modal').className = 'assistant-modal';
    }
  }
  function cerrar() {
    detener();
    ajustar = aceptar = null; botones = []; frase = ''; prefijo = ''; base = '';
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
  function terminar(texto) {
    detener();
    // Confirmar el reemplazo solo si cabe y se recibió una frase final.
    var nueva = texto.replace(/^\s+|\s+$/g, '');
    var limite = el('assistant-input').maxLength || 800;
    if (nueva && base) nueva = base + ' ' + nueva;
    var exceso = nueva.length > limite;
    if (exceso) nueva = '';
    var conservar = nueva.length < 2;
    if (!conservar) { prefijo = base; frase = nueva; }
    registrar(conservar ? 'sin_resultado' : 'resultado');
    if (frase) {
      var avisoCorto = exceso ? 'No cabe la parte nueva. Conservé el texto.' : 'No se añadió texto. Inténtalo de nuevo.';
      mensaje(conservar ? avisoCorto : '¿Buscamos esto?', frase);
      opcion('Buscar', 'buscar');
      if (frase.length + 2 <= limite) opcion('Continuar', 'continuar');
    } else {
      mensaje('Falta tu consulta', 'Escribe o dicta al menos dos caracteres.');
    }
    opcion(prefijo ? 'Repetir última parte' : 'Repetir', 'repetir');
    opcion(frase ? 'Editar' : 'Teclado', 'editar');
    ajustar();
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
    campo = el('voice-field');
    el('assistant-modal').className = 'assistant-modal native-voice';
    mensaje(pista || 'Cuéntame qué te gustaría ver',
      'Escribe o mantén pulsado el micrófono del mando. Pulsa Hecho para revisar.');
    registrar('inicio_teclado');
    campo.value = ''; campo.hidden = false;
    ajustar();
    try { campo.focus(); } catch (error) {
      // Si falla el foco del campo nativo, conservar el borrador en el editor habitual.
      var aplicar = aceptar, texto = frase;
      cerrar(); aplicar('editar', texto);
    }
  }

  window.VozTV = {
    cerrar: cerrar,
    abrir: function (aplicar, alCambiar) { aceptar = aplicar; ajustar = alCambiar; iniciar(); },
    escribiendo: function () { return !!campo; },
    revisar: function () { if (campo) terminar(campo.value); },
    tecla: function (codigo) {
      if (codigo === 37) enfocar(indice - 1);
      if (codigo === 39) enfocar(indice + 1);
      if (codigo === 13 && botones[indice]) botones[indice].onclick();
    }
  };
})();
