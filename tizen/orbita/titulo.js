/* ES5 para Tizen. Una transición al entrar, independiente del mando y la esfera. */
(function () {
  'use strict';
  var title = document.querySelector('h1'),
    question = title.textContent,
    offer = title.getAttribute('data-siguiente'),
    canvas = document.getElementById('particulas'),
    ctx = canvas.getContext('2d'),
    width = canvas.width,
    height = canvas.height,
    colors = ['#f2ffff', '#67eaff', '#93adff'],
    reduced = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)'),
    particles,
    timer,
    request,
    start,
    last;

  // Muestrear la tinta por columnas mantiene cada partícula cerca de su destino.
  function letters(text) {
    var style = window.getComputedStyle(title),
      scale = width / canvas.offsetWidth,
      size = parseFloat(style.fontSize) * scale,
      spacing = parseFloat(style.letterSpacing) * scale,
      points = [];
    ctx.clearRect(0, 0, width, height);
    ctx.font = size + 'px ' + style.fontFamily;
    ctx.textAlign = 'center';
    // Alinear con la línea base del h1, también en motores sin letterSpacing.
    ctx.textBaseline = 'alphabetic';
    ctx.fillStyle = '#fff';
    var length = ctx.measureText(text).width + text.length * spacing;
    if ('letterSpacing' in ctx) ctx.letterSpacing = spacing + 'px';
    ctx.fillText(text, width / 2, height / 2 + size * 0.37, length);
    if ('letterSpacing' in ctx) ctx.letterSpacing = '0px';
    var pixels = ctx.getImageData(0, 0, width, height).data;
    for (var x = 0; x < width; x += 3) {
      for (var y = 0; y < height; y += 3) {
        if (pixels[(y * width + x) * 4 + 3] > 96) points.push({ x: x, y: y });
      }
    }
    ctx.clearRect(0, 0, width, height);
    return points;
  }

  // Guardamos ambas siluetas para reutilizarlas al volver desde SergioFlix.
  function prepare() {
    var from = letters(question),
      to = letters(offer),
      count = Math.max(from.length, to.length),
      dots = [];
    if (!from.length || !to.length) return dots;
    for (var i = 0; i < count; i++) {
      var a = from[Math.floor((i * from.length) / count)],
        b = to[Math.floor((i * to.length) / count)];
      dots.push({
        x: a.x,
        y: a.y,
        dx: b.x - a.x,
        dy: b.y - a.y,
        drift: (Math.random() - 0.5) * 76,
        wave: (Math.random() - 0.5) * 46 + 11 * Math.sin(a.x / 46),
        size: 1 + Math.random() * 1.8
      });
    }
    return dots;
  }

  function finish() {
    if (ctx) ctx.clearRect(0, 0, width, height);
    title.textContent = offer;
    title.style.opacity = '1';
  }

  function frame(now) {
    if (document.hidden) return;
    var elapsed = now - start;
    if (elapsed >= 1500 || (reduced && reduced.matches)) return finish();
    request = window.requestAnimationFrame(frame);
    if (now - last < 31) return;
    last = now;
    // Fundidos de 250 ms. Cambiar el texto real solo cuando es invisible.
    var mix = Math.min(1, elapsed / 250, (1500 - elapsed) / 250);
    if (elapsed >= 750 && title.textContent !== offer) title.textContent = offer;
    title.style.opacity = 1 - mix;
    var t = Math.max(0, Math.min(1, (elapsed - 150) / 1200)),
      progress = (1 - Math.cos(Math.PI * t)) / 2,
      spread = Math.sin(Math.PI * t);
    ctx.clearRect(0, 0, width, height);
    ctx.globalAlpha = mix;
    // Agrupar por color reduce los cambios de estado del lienzo en el televisor.
    for (var k = 0; k < colors.length; k++) {
      ctx.fillStyle = colors[k];
      for (var i = k; i < particles.length; i += colors.length) {
        var p = particles[i],
          x = p.x + p.dx * progress + p.drift * spread,
          y = p.y + p.dy * progress + p.wave * spread;
        ctx.fillRect(x - 1, y - 1, p.size, p.size);
      }
    }
  }

  function begin() {
    if (document.hidden) return;
    if (!ctx || !window.requestAnimationFrame || (reduced && reduced.matches)) return finish();
    try {
      if (!particles) particles = prepare();
    } catch (error) {
      // Algunos motores restringen la lectura de píxeles. Conservar ambas frases.
      console.warn('Órbita: título sin partículas', error.name);
      return finish();
    }
    if (!particles.length) return finish();
    start = performance.now();
    last = -Infinity;
    frame(start);
  }

  function reset() {
    clearTimeout(timer);
    if (window.cancelAnimationFrame) window.cancelAnimationFrame(request);
    if (ctx) ctx.clearRect(0, 0, width, height);
    title.textContent = question;
    title.style.opacity = '1';
    if (!document.hidden) timer = setTimeout(begin, 5000);
  }
  document.addEventListener('visibilitychange', reset, false);
  reset();
})();
