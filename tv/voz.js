/* El teclado del televisor admite escritura y, si dispone de micrófono, dictado.
   Hecho y Buscar envían el texto directamente. Hasta entonces se mantiene separado de la consulta anterior. */
(function () {
  'use strict';
  var campo = null, aceptar, ajustar, botones = [], indice = -1, base = '', ultima = '';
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
    ajustar = aceptar = null; botones = []; base = ''; ultima = '';
    el('voice-copy').textContent = '';
    el('voice-actions').innerHTML = '';
    el('voice-panel').hidden = true;
  }
  function mensaje(titulo, detalle) {
    el('voice-title').textContent = titulo;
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
      ejecutar(accion);
    };
    botones.push(boton);
    el('voice-actions').appendChild(boton);
  }
  function enfocarCampo() {
    if (botones[indice]) botones[indice].className = '';
    indice = -1;
  }
  function editar() {
    enfocarCampo();
    campo.focus();
  }
  function enviar(accion, texto) {
    var aplicar = aceptar;
    cerrar();
    aplicar(accion, texto);
  }
  function ejecutar(accion) {
    if (!campo || !aceptar) return;
    if (accion === 'repetir') {
      // Conservar la toma anterior si se intenta repetir sin dictar texto nuevo.
      if (campo.value) ultima = campo.value;
      campo.value = '';
      mensaje('Repite la última parte', 'Conservaré el resto de la consulta.');
      editar();
      return;
    }
    var parte = campo.value.replace(/^\s+|\s+$/g, '');
    var texto = base && parte ? base + ' ' + parte : base || parte;
    var limite = campo.maxLength || 800;
    if (accion === 'editar' && texto.length <= limite) {
      enviar('editar', texto);
      return;
    }
    if (!parte || texto.length < 2 || texto.length > limite) {
      if (!parte && ultima) {
        campo.value = ultima; ultima = '';
        mensaje('Conservé la última parte', base);
        editar();
        return;
      }
      el('voice-copy').textContent = texto.length > limite ?
        'La consulta supera los 800 caracteres. Acorta la última parte.' :
        'Escribe o dicta tu consulta antes de buscar.';
      editar();
      return;
    }
    if (accion === 'continuar') {
      if (texto.length + 2 > limite) {
        el('voice-copy').textContent = 'No queda espacio para otra frase.';
        editar();
        return;
      }
      base = texto; ultima = '';
      if (botones.length === 2) {
        opcion('Repetir última parte', 'repetir');
        opcion('Editar todo', 'editar');
      }
      mensaje('Añade otra frase', base);
      campo.value = '';
      editar();
      return;
    }
    enviar('buscar', texto);
  }
  function iniciar() {
    botones = []; indice = -1;
    el('voice-panel').hidden = false;
    el('voice-actions').innerHTML = '';
    campo = el('voice-field');
    el('assistant-modal').className = 'assistant-modal native-voice';
    mensaje('Cuéntame qué te gustaría ver',
      'Escribe o dicta con el micrófono del mando. Pulsa Hecho para buscar.');
    opcion('Buscar', 'buscar');
    opcion('Continuar', 'continuar');
    registrar('inicio_teclado');
    campo.value = ''; campo.hidden = false;
    ajustar();
    campo.onfocus = enfocarCampo;
    try { campo.focus(); } catch (error) {
      // Si falla el foco del campo nativo, conservar el borrador en el editor habitual.
      enviar('editar', '');
    }
  }

  window.VozTV = {
    cerrar: cerrar,
    abrir: function (aplicar, alCambiar) { aceptar = aplicar; ajustar = alCambiar; iniciar(); },
    escribiendo: function () { return indice < 0; },
    buscar: function () { ejecutar('buscar'); },
    acciones: function () { enfocar(0); },
    tecla: function (codigo) {
      if (codigo === 38) editar();
      if (codigo === 37) enfocar(indice - 1);
      if (codigo === 39) enfocar(indice + 1);
      if (codigo === 13 && botones[indice]) botones[indice].onclick();
    }
  };
})();
