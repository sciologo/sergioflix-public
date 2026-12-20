/* Constelación, ES5 para Tizen. Las figuras acompañan peticiones reales.
   Ninguna transición controla la navegación ni la duración de la espera. */
(function () {
  'use strict';

  var pi = Math.PI, sin = Math.sin, cos = Math.cos;

  // Cada punto conserva su destino mientras cambia el brillo. Se calcula una
  // sola vez por pantalla, nunca dentro del bucle de dibujo.
  function destino(tipo, p, i, total) {
    var k = p.anillo - 1, u = i / total, a = u * 2 * pi;
    var x, y, giro, r;
    if (tipo === 'ficha') {
      var tramo = u * 3;
      x = tramo < 1 ? -27 + tramo * 71 : tramo < 2 ? 44 - (tramo - 1) * 71 : -27;
      y = tramo < 2 ? (tramo - 1) * 41 : 41 - (tramo - 2) * 82;
      return [x * 1.45, y * 1.45];
    }
    if (tipo === 'list') {
      return [76 * Math.pow(sin(a), 3),
        -4.7 * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)) - 10];
    }
    if (tipo === 'tv') {
      // Dos juegos de ondas salen del mismo emisor.
      r = 37 + 27 * p.anillo;
      a = ((u * 2) % 1 - .5) * 1.68;
      if (i % 7 === 0) return [9 * cos(i), 9 * sin(i)];
      return [(i < total / 2 ? -1 : 1) * r * cos(a), r * sin(a)];
    }
    if (tipo === 'karaoke') {
      if (u < .55) {
        a = u / .55 * 2 * pi;
        return [29 * cos(a), -22 + 49 * sin(a)];
      }
      if (u < .85) {
        a = (u - .55) / .30 * pi;
        return [48 * cos(a), -1 + 46 * sin(a)];
      }
      return u < .92 ? [0, 45 + (u - .85) * 420] : [(u - .96) * 590, 74];
    }
    if (tipo === 'movie' || tipo === 'series') {
      // Abanico de carátulas en Películas y tres episodios apilados en Series.
      var lado = u * 4;
      x = lado < 1 ? 2 * lado - 1 : lado < 2 ? 1 : lado < 3 ? 5 - 2 * lado : -1;
      y = lado < 1 ? -1 : lado < 2 ? 2 * lado - 3 : lado < 3 ? 1 : 7 - 2 * lado;
      if (tipo === 'series') return [x * 72 + k * 11, y * 17 + k * 46];
      giro = k * .23;
      return [k * 66 + 34 * x * cos(giro) - 49 * y * sin(giro),
        49 * y * cos(giro) + 34 * x * sin(giro) + Math.abs(k) * 14];
    }
    return [p.sx, p.sy];
  }

  function animar(lienzo, tipo, desde, marca) {
    var ctx, recurso, metas, timer, inicio = typeof desde === 'number' ? desde : Date.now();
    var logo = tipo === 'home', ficha = tipo === 'ficha', esfera = tipo === 'assistant';
    var quieto = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    function parar() {
      if (timer) window.clearInterval(timer);
      timer = null;
      lienzo.hidden = true;
      if (marca) { marca.style.opacity = ''; lienzo.style.opacity = ''; }
    }

    function cuadro() {
      // Tras la transición queda el SVG. Evitar repintar el lienzo invisible.
      var transcurrido = Date.now() - inicio;
      if (logo && timer && transcurrido >= 1500) {
        if (marca) { parar(); return; }
        window.clearInterval(timer);
        timer = null;
        return;
      }
      if (document.hidden) return;
      var t = quieto ? 3 : Math.max(0, transcurrido) / 1000;
      if (marca) {
        // La transición continúa en el mismo punto aunque cambie el documento.
        var mezcla = Math.max(0, Math.min(1, (transcurrido - 1060) / 420));
        marca.style.opacity = String(mezcla);
        lienzo.style.opacity = String(1 - mezcla);
      }
      var pulso = 1 + .025 * sin(2.6 * t);
      ctx.clearRect(0, 0, lienzo.width, lienzo.height);
      ctx.globalCompositeOperation = 'lighter';
      for (var i = 0; i < recurso.puntos.length; i++) {
        var p = recurso.puntos[i], meta = metas[i];
        var f = (t - p.fase * (logo ? .24 : .06)) / (logo ? .82 : .30);
        f = Math.max(0, Math.min(1, f));
        f = f * f * (3 - 2 * f);
        var a = p.angulo + t * (.55 + .38 * p.fase) + (1 - f) * 2.7;
        var x = p.r * cos(a), z = p.r * sin(a), y = .91 * p.y + .4 * z;
        var brillo = .55 + .35 * z;
        if (esfera) {
          x *= 110; y *= 110;
        } else {
          x = ficha ? p.sx : x * (logo ? 241 : 103);
          y = ficha ? p.sy : y * 108;
          var ancho = logo ? 1.8 : 3.1;
          x += f * (meta[0] * pulso + ancho * sin(2 * t + p.angulo) - x);
          y += f * (meta[1] * pulso + ancho * cos(2 * t + p.angulo) - y);
          brillo += f * (.59 + .22 * cos(meta[1] * .06 - 3 * t) + .16 * p.fase - brillo);
          if (tipo === 'movie' && p.anillo !== 1) brillo *= .62;
        }
        var luz = p.fase > (esfera ? .8 : .94) ? 2 : p.fase > .58 ? 1 : 0;
        ctx.globalAlpha = brillo;
        ctx.drawImage(recurso.luces[luz], lienzo.width / 2 + x - p.tam / 2,
          lienzo.height / 2 + y - p.tam / 2, p.tam, p.tam);
      }
    }

    try {
      ctx = lienzo.getContext && lienzo.getContext('2d');
      if (!ctx || !window.OrbitaTV) return null;
      recurso = window.OrbitaTV.particulas(marca ? inicio : undefined);
      metas = recurso.puntos.map(function (p, i, lista) { return destino(tipo, p, i, lista.length); });
      lienzo.hidden = false;
      cuadro();
      if (!quieto) timer = window.setInterval(function () {
        try { cuadro(); } catch (error) { parar(); }
      }, 40);
      return parar;
    } catch (error) {
      // Sin Canvas se conserva la marca estática y la rueda de la aplicación.
      parar();
      return null;
    }
  }

  window.ConstelacionTV = animar;
})();
