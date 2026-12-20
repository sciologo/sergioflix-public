/* Dos lienzos pequeños e independientes del reproductor. ES5 para Tizen.
   El texto nunca sale del campo durante el dibujo. Solo se mide el evento de entrada. */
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

  window.OrbitaIA = function (canvas, tipo) {
    var c;
    try { c = canvas.getContext('2d'); } catch (error) { return null; }
    if (!c) return null;
    var quieto = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    var reloj = 0, energia = 0, impulso = 0, anterior = Date.now(), timer;
    canvas.hidden = false;
    function parar() {
      window.clearInterval(timer);
      canvas.hidden = true;
    }
    function cuadro() {
      var ahora = Date.now(), dt = Math.min(.1, Math.max(0, ahora - anterior) / 1000);
      anterior = ahora;
      if (document.hidden) return;
      impulso *= Math.exp(-dt * 3.8);
      energia += (impulso - energia) * (1 - Math.exp(-dt * 13));
      reloj += dt * (1 + energia * 1.7);
      try {
        c.clearRect(0, 0, canvas.width, canvas.height);
        c.globalCompositeOperation = 'lighter';
        if (tipo === 'halo') halo(c, reloj);
        else if (tipo === 'buscando' && !quieto) esfera(c, reloj * 1.6, .57 + .22 * sin(reloj * 5));
        else esfera(c, reloj, energia);
      } catch (error) { parar(); } // Mantener el acceso y el campo incluso sin soporte gráfico.
    }
    if (!quieto) timer = window.setInterval(cuadro, 50);
    cuadro();
    return { parar: parar, pulso: function () { impulso = Math.min(1.45, impulso + 1); } };
  };
})();
