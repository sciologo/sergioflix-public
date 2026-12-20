/* Órbita del asistente. ES5 para Tizen. Solo se dibujan frases de estado,
   nunca el texto que escribió o dictó el usuario. */
(function () {
  'use strict';

  var sin = Math.sin, cos = Math.cos, vuelta = 2 * Math.PI;
  function punto(c, x, y, r) { c.fillRect(x - r / 2, y - r / 2, r, r); }

  function halo(c, t) {
    for (var j = 0; j < 9; j++) {
      c.fillStyle = j % 2 ? '#29bfec' : '#427bff';
      c.globalAlpha = .74;
      for (var i = 0; i < 148; i++) {
        var a = i * vuelta / 148 + t * .38;
        var r = 63 + j + sin(5 * a + j * .46 + t) * 4;
        punto(c, 90 + cos(a) * r, 90 + sin(a) * r, 1.65);
      }
    }
  }

  // Proyección de anillos de latitud. Reutilizar la malla y el polvo estelar en cada cuadro.
  var malla = [], polvo = [];
  function preparar() {
    for (var j = 0; j < 47; j++) {
      var b = (j / 46 - .5) * Math.PI, n = Math.ceil(95 * cos(b)) + 4;
      var fila = { b: b, cb: cos(b), sb: sin(b), puntos: [] };
      for (var i = 0; i < n; i++) {
        var a = vuelta * i / n + b * 1.25;
        fila.puntos.push({ x: cos(a), z: sin(a), fase: 3 * a + 4 * b });
      }
      malla.push(fila);
    }
    for (var k = 0; k < 300; k++) {
      polvo.push([Math.random() * vuelta, Math.random(), Math.random()]);
    }
  }

  function esfera(c, t, e) {
    if (!malla.length) preparar();
    var i, j, a, r, x, y, z;
    c.fillStyle = '#61bfff';
    for (i = 0; i < polvo.length; i++) {
      var s = polvo[i];
      a = s[0] + t * (s[2] - .5) * .12;
      r = 100 + 176 * s[1] * s[1] + 35 * e;
      c.globalAlpha = .22 + s[2] * .55;
      punto(c, 320 + cos(a) * r, 150 + sin(a) * (73 + 62 * s[1]), 1 + s[2] * 1.75);
    }
    // La intensidad responde al ritmo de entrada y decae con el tiempo real.
    var giro = t * .36, cg = cos(giro), sg = sin(giro);
    var tilt = .3 + .15 * sin(t * .73), ct = cos(tilt), st = sin(tilt);
    var ang = -.41 + .15 * sin(t * .41), ca = cos(ang), sa = sin(ang);
    for (j = 0; j < malla.length; j++) {
      var fila = malla[j], b = fila.b;
      var base = 98 + 5 * sin(b * 9 - t * 2) + e * (7 + 6 * sin(b * 14 - t * 5));
      var onda = 10 * cos(5 * b - t * .86) + e * 8;
      c.fillStyle = j % 6 === 0 ? '#bcfaff' : j < 21 ? '#42dcff' : j < 31 ? '#459aff' : '#8582ff';
      for (i = 0; i < fila.puntos.length; i++) {
        var p = fila.puntos[i];
        r = base + sin(p.fase + 2.08 * t) * onda;
        x = r * fila.cb * (p.x * cg - p.z * sg);
        z = r * fila.cb * (p.z * cg + p.x * sg);
        y = r * fila.sb * ct - z * st;
        var frente = (r * fila.sb * st + z * ct) / 135;
        c.globalAlpha = frente < 0 ? .37 : .77;
        punto(c, 320 + x * ca - y * sa, 150 + x * sa + y * ca, 2.2 + frente);
      }
    }
    for (j = 0; j < 9; j++) {
      c.fillStyle = j % 4 ? '#259cff' : '#8fffff';
      c.globalAlpha = .58;
      for (i = 0; i < 195; i++) {
        a = vuelta * i / 195 + t * .31;
        r = 102 + sin(a * 3 + t) * 5 + e * (sin(a * 7 - t * 5) * 7 + 5) + 4 * sin(a * 9 + t + j * .42) + j;
        punto(c, 320 + cos(a) * r, 150 + sin(a) * r, 1.7);
      }
    }
    for (j = 0; j < 4; j++) {
      var inclinacion = -.17 + j * .076 + .04 * sin(t * .57 + j);
      var w = 201 + j * 21 + e * 25, h = 20 + j * 5 + e * 11;
      a = t * (j % 2 ? -.7 : .54) + j * 4;
      c.save(); c.translate(320, 150); c.rotate(inclinacion);
      c.save(); c.scale(w, h); c.beginPath(); c.arc(0, 0, 1, 0, vuelta); c.restore();
      c.globalAlpha = .47; c.strokeStyle = '#409fff'; c.stroke();
      x = w * cos(a); y = h * sin(a);
      c.fillStyle = '#218aff'; punto(c, x, y, 9);
      c.globalAlpha = 1; c.fillStyle = '#deffff'; punto(c, x, y, 4);
      c.restore();
    }
  }

  // Una máscara por frase. Los puntos salen del borde de la órbita y se
  // acomodan en los trazos. Durante la lectura no se repinta este lienzo.
  function rotulo(lienzo, estado, frases) {
    var c = lienzo.getContext('2d'), inicio = Date.now(), indice = -1, puntos, fijo;
    // El primer mensaje debe poder leerse incluso en búsquedas de dos segundos.
    // La última frase queda estable. Ninguna transición retrasa la respuesta.
    var cambios = [0, 1600, 4200], centro = lienzo.width / 2;
    c.font = '500 52px "Segoe UI", "Samsung One", Roboto, Arial, sans-serif';
    c.textAlign = 'center'; c.textBaseline = 'middle';

    function texto(frase, opacidad) {
      c.globalAlpha = opacidad;
      c.fillStyle = '#eafaff';
      c.fillText(frase, centro, 308, lienzo.width - 80);
    }

    function prepararFrase(frase) {
      c.clearRect(0, 0, lienzo.width, lienzo.height);
      texto(frase, 1);
      var pixeles = c.getImageData(0, 268, lienzo.width, 80).data;
      puntos = [];
      for (var y = 0; y < 80; y += 4) {
        for (var x = 0; x < lienzo.width; x += 4) {
          if (pixeles[(y * lienzo.width + x) * 4 + 3] < 96) continue;
          var a = Math.random() * vuelta;
          puntos.push({ x: x, y: 268 + y, a: a, lado: x < centro ? -1 : 1,
            demora: Math.abs(x - centro) / centro * .28 + Math.random() * .18 });
        }
      }
      if (!puntos.length) throw new Error('No se pudo trazar el mensaje');
      lienzo.hidden = false;
    }

    return function (ahora, giro) {
      var ms = Math.max(0, ahora - inicio), siguiente = 0;
      while (siguiente + 1 < frases.length && ms >= cambios[siguiente + 1]) siguiente++;
      var fase = ms - cambios[siguiente];
      var resto = siguiente + 1 < frases.length ? cambios[siguiente + 1] - ms : Infinity;
      var salir = resto < 200;
      if (siguiente !== indice) {
        indice = siguiente;
        if (estado.textContent !== frases[indice]) estado.textContent = frases[indice];
        prepararFrase(frases[indice]);
        fijo = false;
      }
      if (fijo && !salir) return;
      c.clearRect(0, 0, lienzo.width, lienzo.height);
      var avance = Math.min(1, salir ? resto / 200 : fase / 400);
      if (avance >= 1) { texto(frases[indice], 1); fijo = true; return; }
      // Primero se lee la silueta de puntos y después se completa el trazo.
      var recorrido = Math.min(1, avance / .69);
      var tinta = Math.max(0, (avance - .8) / .2);
      if (tinta) texto(frases[indice], tinta);
      c.globalAlpha = (1 - tinta) * .91;
      for (var i = 0; i < puntos.length; i++) {
        var p = puntos[i], a = p.a + giro;
        var u = Math.max(0, (recorrido - p.demora) / (1 - p.demora));
        u = u * u * (3 - 2 * u);
        var origen = centro + p.lado * (116 + 88 * cos(a));
        var curva = 4 * u * (1 - u);
        var x = origen + (p.x - origen) * u + curva * (92 * sin(a) + p.lado * 128);
        var y = p.y * u + (1 - u) * (66 + 45 * sin(a)) + curva * 52 * cos(a);
        c.fillStyle = i % 5 === 0 ? '#f4feff' : i % 3 ? '#65eaff' : '#418fff';
        punto(c, x, y, 1.6 + 2 * u);
      }
    };
  }

  window.OrbitaIA = function (canvas, tipo) {
    var c;
    try { c = canvas.getContext('2d'); } catch (error) { return null; }
    if (!c) return null;
    var quieto = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    var reloj = 0, energia = 0, impulso = 0, anterior = Date.now(), timer;
    var letras = null, lienzoTexto = null;
    function ocultarTexto() {
      if (lienzoTexto) lienzoTexto.hidden = true;
      letras = lienzoTexto = null;
    }
    function parar() {
      ocultarTexto();
      window.clearInterval(timer);
      canvas.hidden = true;
    }
    function cuadro() {
      var ahora = Date.now(), dt = Math.min(.1, Math.max(0, ahora - anterior) / 1000);
      anterior = ahora;
      if (document.hidden) return;
      impulso *= Math.exp(-dt * 3.8);
      energia += (impulso - energia) * (1 - Math.exp(-dt * 13));
      // Conservar la fase al pasar de buscar a proponer y al recorrer las tarjetas.
      reloj += dt * (tipo === 'buscando' ? 1.6 : tipo === 'propuestas' ? .55 : 1 + energia * 1.7);
      try {
        c.clearRect(0, 0, canvas.width, canvas.height);
        c.globalCompositeOperation = 'lighter';
        if (tipo === 'halo') halo(c, reloj);
        else if (tipo === 'buscando' && !quieto) esfera(c, reloj, .57 + .22 * sin(reloj * 3.125));
        else esfera(c, reloj, energia);
      } catch (error) { parar(); } // Mantener el acceso y el campo incluso sin soporte gráfico.
      if (letras) {
        try { letras(ahora, reloj); } catch (error) { ocultarTexto(); }
      }
    }
    canvas.hidden = false;
    if (!quieto) timer = window.setInterval(cuadro, 50);
    cuadro();
    return {
      parar: parar,
      pulso: function () { impulso = Math.min(1.45, impulso + 1); },
      modo: function (nuevo) {
        if (tipo === nuevo) return;
        ocultarTexto();
        tipo = nuevo;
      },
      mensajes: function (lienzo, estado, frases) {
        if (quieto || canvas.hidden || !lienzo || !lienzo.getContext) return;
        lienzoTexto = lienzo;
        try {
          letras = rotulo(lienzo, estado, frases);
          letras(Date.now(), reloj);
        } catch (error) { ocultarTexto(); }
      }
    };
  };
})();
