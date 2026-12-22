/* ES5 para Tizen. Fondo estático y esfera animada por separado. */
(function () {
  'use strict';
  var sky = document.getElementById('sky').getContext('2d'),
    c = document.getElementById('motion').getContext('2d'),
    scale = 0.7,
    pi = Math.PI,
    tau = 2 * pi,
    sin = Math.sin,
    cos = Math.cos,
    pow = Math.pow,
    randSeed = 26;
  function rnd() {
    randSeed = (randSeed * 16807) % 2147483647;
    return randSeed / 2147483647;
  }
  function haze(g, x, y, r, h, rgb, a) {
    g.save();
    g.translate(x, y);
    g.scale(1, h / r);
    var grad = g.createRadialGradient(0, 0, 0, 0, 0, r);
    grad.addColorStop(0, 'rgba(' + rgb + ',' + a + ')');
    grad.addColorStop(0.42, 'rgba(' + rgb + ',' + a * 0.36 + ')');
    grad.addColorStop(1, 'rgba(' + rgb + ',0)');
    g.fillStyle = grad;
    g.fillRect(-r, -r, r * 2, r * 2);
    g.restore();
  }
  function line(g, x, y, rx, ry, ang, start, end, col, weight) {
    g.save();
    g.translate(x, y);
    g.rotate(ang);
    g.save();
    g.scale(rx, ry);
    g.beginPath();
    g.arc(0, 0, 1, start, end);
    g.restore();
    g.strokeStyle = col;
    g.lineWidth = weight;
    g.stroke();
    g.restore();
  }
  function star(g, x, y, n, color) {
    haze(g, x, y, 10 * n, 10 * n, color, 0.54);
    haze(g, x, y, 28 * n, 1.4 * n, color, 0.78);
    g.fillStyle = '#f7ffff';
    g.beginPath();
    g.arc(x, y, n * 1.7, 0, tau);
    g.fill();
  }
  var blue = '54,149,255',
    ice = '78,226,255';
  sky.globalCompositeOperation = 'lighter';
  // Fondo fijo separado del movimiento para mantener el texto estable.
  for (var i = 0; i < 3500; i++) {
    var x = rnd() * 1600,
      y = rnd() * 900,
      l = rnd(),
      q = rnd();
    sky.globalAlpha = (0.04 + pow(l, 6) * 0.72) * Math.min(1, Math.max(0.08, (736 - y) / 200));
    sky.fillStyle = q > 0.5 ? '#83bfff' : '#bfefff';
    var s = 0.5 + 1.6 * pow(l, 9);
    sky.fillRect(x, y, s, s);
  }
  sky.globalAlpha = 1;

  haze(sky, 800, 360, 560, 249, '20,96,242', 0.2);
  haze(sky, 800, 360, 330, 316, '23,112,255', 0.3);
  // Manto de puntos en perspectiva a ambos lados del orbe.
  for (var j = 0; j < 56; j++) {
    var f = j / 56;
    for (var i = 0; i < 219; i++) {
      var x = i * 7.4 + f * 34,
        u = (x - 800) / 800;
      var y =
        361 + 122 * f + sin(5 * u + f * 1.5) * 57 + cos(8 * u - f * 2) * 26 + sin(10 * u + 6 * f) * 23;
      var a = pow(Math.abs(u), 1.3) * (0.035 + 0.34 * pow(1 - f, 2)) * (0.28 + 0.72 * rnd());
      sky.fillStyle = j % 4 ? '#3a8dff' : '#65e3ff';
      sky.globalAlpha = a;
      sky.fillRect(x, y, 1.9, 1.9);
    }
  }
  sky.globalAlpha = 1;
  // El halo y el reflejo acompañan a la esfera sin escalar el cielo completo.
  sky.save();
  sky.translate(800, 360);
  sky.scale(scale, scale);
  sky.translate(-800, -322);
  haze(sky, 800, 526, 320, 20, blue, 0.2);
  haze(sky, 800, 526, 219, 2, ice, 0.68);
  for (i = 0; i < 1050; i++) {
    var ang = rnd() * tau,
      r = 191 + pow(rnd(), 1.9) * 405;
    var px = 800 + cos(ang) * r,
      py = 322 + sin(ang) * r * 0.62;
    if (py < 148 || py > 517 || (px - 800) * (px - 800) + (py - 322) * (py - 322) < 184 * 184) continue;
    sky.fillStyle = '#83deff';
    sky.globalAlpha = 0.1 + rnd() * 0.65;
    sky.fillRect(px, py, 1 + rnd() * 2, 1.6);
  }
  sky.restore();

  // Latitudes deformadas en 3D. La mitad posterior se atenúa en función de la profundidad.
  var rows = [];
  for (var j = 0; j <= 41; j++) {
    var b = pi * (j / 41 - 0.5),
      n = Math.floor(85 * cos(b)) + 3,
      row = [];
    for (var i = 0; i < n; i++) {
      var u = (tau * i) / n + 1.1 * b;
      row.push([cos(u), sin(u), sin(4 * u + 6 * b), cos(4 * u + 6 * b), rnd()]);
    }
    rows.push({ b: b, points: row });
  }
  function render(t, e) {
    var zoom = 1 + 0.013 * sin(t * 1.2) + 0.046 * e;
    c.scale(zoom, zoom);
    var spin = t * 0.19,
      cs = cos(spin),
      ss = sin(spin),
      ct = cos(0.44 + 0.22 * sin(t * 0.4)),
      st = sin(0.44 + 0.22 * sin(t * 0.4));
    function orbit(j, front) {
      var tilt = [-0.19, 0.098, -0.063, 0.235][j] + 0.043 * sin(t * 0.28 + j),
        rx = 411 - 25 * j,
        ry = 55 + 7 * j + 13 * cos(j + t * 0.45);
      line(
        c,
        0,
        0,
        rx,
        ry,
        tilt,
        front ? 0 : pi,
        front ? pi : tau,
        front ? 'rgba(92,206,255,.55)' : 'rgba(50,136,255,.34)',
        1.15
      );
      var a = t * (j % 2 ? 0.41 : -0.31) + 1.87 * j + 0.28;
      for (var k = 0; k < 2; k++) {
        a += pi;
        if (sin(a) > 0 !== front) continue;
        var xx = rx * cos(a),
          yy = ry * sin(a),
          x = xx * cos(tilt) - yy * sin(tilt),
          y = xx * sin(tilt) + yy * cos(tilt);
        star(c, x, y, k === 0 ? 1.45 : 2.15, j === 1 ? '129,108,255' : ice);
        line(c, 0, 0, rx, ry, tilt, a - 0.094, a + 0.094, 'rgba(150,231,255,.6)', 1.5);
      }
    }
    for (var j = 0; j < 4; j++) orbit(j, false);
    c.globalCompositeOperation = 'source-over';
    var disk = c.createRadialGradient(-19, -27, 0, 0, 0, 157);
    disk.addColorStop(0, '#074587');
    disk.addColorStop(0.58, '#031541');
    disk.addColorStop(0.88, '#07398b');
    disk.addColorStop(1, '#1068c0');
    c.beginPath();
    c.arc(0, 0, 156, 0, tau);
    c.fillStyle = disk;
    c.fill();
    c.globalCompositeOperation = 'lighter';
    haze(c, -18, -36, 120, 114, '18,137,209', 0.27);
    haze(c, 0, -142, 140, 53, '5,196,255', 0.42);
    haze(c, 3, 143, 128, 75, '101,38,255', 0.48);
    // Girar las posiciones permite dibujar puntos alineados a los ejes del lienzo.
    var angle = -0.46 + 0.14 * cos(0.33 * t),
      ca = cos(angle),
      sa = sin(angle),
      w = cos(t * 1.07),
      h = sin(t * 1.07);
    for (j = 0; j < rows.length; j++) {
      var row = rows[j],
        ph = row.b,
        cb = cos(ph),
        sb = sin(ph);
      var r0 = 149 + 6.5 * sin(8 * ph - 1.4 * t),
        rip = 8 * cos(4 * ph + t * 0.85);
      c.fillStyle = j % 9 === 3 ? '#b8f9ff' : ph < -0.22 ? '#2cdeff' : ph < 0.36 ? '#359aff' : '#8470ff';
      for (var i = 0; i < row.points.length; i++) {
        var p = row.points[i],
          rad = r0 + rip * (w * p[2] + h * p[3]),
          x = rad * cb * (p[0] * cs - p[1] * ss),
          z = rad * cb * (p[1] * cs + p[0] * ss),
          y = rad * sb * ct - z * st;
        var front = (rad * sb * st + z * ct) / 158,
          sz = (2.15 + front * 0.93 + p[4] * 0.97) / scale;
        c.globalAlpha = (front < 0 ? 0.15 : 0.56 + 0.32 * front) * (0.62 + 0.38 * p[4]);
        c.fillRect(x * ca - y * sa, x * sa + y * ca, sz, sz);
      }
    }
    // Borde de luz y escalas concéntricas que giran a velocidades diferentes.
    for (j = 0; j < 14; j++) {
      c.beginPath();
      for (i = 0; i <= 116; i++) {
        var a = (tau * i) / 116,
          rad =
            155 + j * 1.15 + 5 * sin(3 * a + t * 0.83 + j * 0.19) + 3.5 * sin(a * 7 - 0.92 * t + j * 0.24);
        c.lineTo(rad * cos(a), rad * sin(a));
      }
      c.strokeStyle = j % 4 ? '#1289fa' : '#43fbff';
      c.globalAlpha = 0.31;
      c.lineWidth = 1.1;
      c.stroke();
    }
    c.globalAlpha = 1;
    line(c, 0, 0, 184, 184, 0, 0, tau, 'rgba(68,172,253,.36)', 1);
    // Agrupar las marcas por grosor evita 144 trazos independientes por cuadro.
    for (j = 0; j < 2; j++) {
      c.beginPath();
      for (i = 0; i < 144; i += j ? 6 : 1) {
        if (!j && i % 6 === 0) continue;
        var a = (tau * i) / 144 - t * 0.07,
          rad = j ? 194 : 190;
        c.moveTo(187 * cos(a), 187 * sin(a));
        c.lineTo(rad * cos(a), rad * sin(a));
      }
      c.strokeStyle = j ? '#7edfff' : '#2968ad';
      c.lineWidth = j ? 1.7 : 1;
      c.stroke();
    }
    for (i = 0; i < 5; i++) {
      var a = t * 0.18 + (i * tau) / 5;
      line(c, 0, 0, 199, 199, 0, a, a + 0.33, 'rgba(84,202,255,.8)', 1.6);
      star(c, 199 * cos(a), 199 * sin(a), 0.59, ice);
    }
    for (j = 0; j < 4; j++) orbit(j, true);
    for (i = 0; i < 66; i++) {
      var a = t * 0.069 + i * 2.387,
        r = 240 + ((i * 41) % 240),
        x = r * cos(a),
        y = sin(a) * r * 0.39;
      c.globalAlpha = 0.48 + 0.42 * sin(i + t);
      c.fillStyle = '#90eaff';
      c.fillRect(x, y, 2.6, 2.6);
    }
  }

  // Sincronizar con la pantalla a unos 30 fps, sin acumular cuadros atrasados.
  var reduced = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)');
  var sync = window.requestAnimationFrame && window.cancelAnimationFrame,
    timer,
    origin = performance.now(),
    last;
  function frame(now) {
    if (document.hidden) return;
    var quiet = reduced && reduced.matches;
    if (!quiet && sync) timer = window.requestAnimationFrame(frame);
    if (sync && now - last < 31) return;
    last = now;
    c.clearRect(0, 0, c.canvas.width, c.canvas.height);
    c.save();
    c.translate(c.canvas.width / 2, c.canvas.height / 2);
    c.scale(scale, scale);
    c.globalCompositeOperation = 'lighter';
    render(quiet ? 1.8 : (now - origin) / 1000, 0);
    c.restore();
    if (!quiet && !sync) timer = setTimeout(drawNow, 33);
  }
  function drawNow() {
    frame(performance.now());
  }
  function resume() {
    if (sync) window.cancelAnimationFrame(timer);
    else clearTimeout(timer);
    last = -Infinity;
    if (!document.hidden) drawNow();
  }
  document.addEventListener('visibilitychange', resume, false);
  if (reduced && reduced.addListener) reduced.addListener(resume);
  resume();
})();
