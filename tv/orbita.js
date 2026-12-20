/* Órbita para Tizen (ES5). Solo representa la espera. No abre el video ni programa su inicio. */
(function () {
  'use strict';

  // La latencia de un directo no sirve para estimar la preparación de una película.
  var cine = perfil('sergioflix.orbita.v1', [4600, 800, 22000]);
  var directo = perfil('sergioflix.orbita.tv.v1', [1800, 4400, 2600]);
  var tiempos = cine, base, meta, tramos = [0, 20, 55, 100];
  var paso = -1, inicio, referencia, titulo, logro, timer, anterior, visible;
  var lienzo, ctx, puntos = [], luces = [], movimiento, origen, forma, formaInicial, cambio;
  var pi = Math.PI, sin = Math.sin, cos = Math.cos;
  function el(id) { return document.getElementById(id); }

  function valida(ms) { return typeof ms === 'number' && ms > 0 && ms <= 600000; }
  function perfil(clave, inicial) {
    var muestras = [[], [], []];
    try {
      var datos = JSON.parse(localStorage.getItem(clave) || '[]');
      for (var k = 0; k < 3; k++) {
        if (Array.isArray(datos[k])) muestras[k] = datos[k].slice(-9).filter(valida);
      }
    } catch (error) { /* Sin almacenamiento se aprende durante esta sesión. */ }
    return { clave: clave, inicial: inicial, muestras: muestras };
  }

  function mediana(i) {
    var lista = tiempos.muestras[i].slice();
    if (lista.length < 3) lista.push(tiempos.inicial[i]);
    lista.sort(function (a, b) { return a - b; });
    var mitad = Math.floor(lista.length / 2);
    return (lista[mitad] + lista[Math.floor((lista.length - 1) / 2)]) / 2;
  }

  function registrar(ms) {
    if (paso < 0 || !valida(ms)) return;
    var lista = tiempos.muestras[paso];
    lista.push(ms);
    if (lista.length > 9) lista.shift();
    try { localStorage.setItem(tiempos.clave, JSON.stringify(tiempos.muestras)); } catch (error) { /* memoria */ }
  }

  // Se reutilizan tres pequeñas texturas. Nada de sombras o filtros por partícula.
  function luz(color) {
    var sprite = document.createElement('canvas');
    sprite.width = sprite.height = 20;
    var pincel = sprite.getContext('2d');
    var halo = pincel.createRadialGradient(10, 10, 0, 10, 10, 10);
    halo.addColorStop(0, 'rgba(' + color + ',1)');
    halo.addColorStop(.18, 'rgba(' + color + ',.95)');
    halo.addColorStop(.26, 'rgba(' + color + ',.22)');
    halo.addColorStop(1, 'rgba(' + color + ',0)');
    pincel.fillStyle = halo;
    pincel.fillRect(0, 0, 20, 20);
    return sprite;
  }

  // Constelación comparte solo las texturas y coordenadas. Cada pantalla tiene
  // su propio lienzo, reloj y estado de carga.
  function particulas(semilla) {
    if (puntos.length) return { puntos: puntos, luces: luces };
    // Solo el arranque comparte una semilla visual entre los dos documentos.
    var valor = semilla ? semilla % 2147483646 + 1 : 0;
    function azar() {
      if (!valor) return Math.random();
      valor = (valor * 16807) % 2147483647;
      return valor / 2147483647;
    }
    luces = [luz('255,42,61'), luz('255,91,103'), luz('255,219,213')];
    // Pares de bordes de la cinta en las coordenadas de marca.svg. La mitad
    // inferior es la misma curva girada 180°. No se leen píxeles en el TV.
    var cinta = [[108, 27, 86, 43], [94, 15, 75, 34], [77, 8, 66, 31],
      [59, 6, 59, 30], [36, 10, 48, 31], [20, 20, 43, 34], [12, 38, 41, 38],
      [16, 55, 42, 42], [28, 64, 47, 46], [45, 69, 54, 47.4], [59, 71.6, 59, 48.4]];
    for (var i = 0; i < 420; i++) {
      var y = azar() * 2 - 1, u = azar() * (cinta.length - 1);
      var j = Math.floor(u), a = cinta[j], b = cinta[j + 1], f = u - j;
      var v = azar(), escala = (i % 2 ? 1 : -1) * 1.55;
      var xMarca = (1 - f) * (a[0] + v * (a[2] - a[0])) + f * (b[0] + v * (b[2] - b[0]));
      var yMarca = (1 - f) * (a[1] + v * (a[3] - a[1])) + f * (b[1] + v * (b[3] - b[1]));
      puntos.push({ y: y, r: Math.sqrt(1 - y * y), angulo: azar() * 2 * pi,
        anillo: i % 3, fase: azar(), tam: 10 + 10 * Math.pow(azar(), 3),
        sx: (xMarca - 59) * escala, sy: (yMarca - 60) * escala });
    }
    return { puntos: puntos, luces: luces };
  }

  function preparar() {
    lienzo = el('orbita');
    ctx = lienzo.getContext && lienzo.getContext('2d');
    if (ctx) particulas();
  }

  function dibujar(ahora) {
    var t = movimiento ? (ahora - origen) / 1000 : 0;
    var f = movimiento ? Math.min(1, Math.max(0, (ahora - cambio) / 850)) : 1;
    forma = formaInicial + (paso - formaInicial) * f * f * (3 - 2 * f);
    var esfera = Math.max(0, 1 - forma), marca = Math.max(0, forma - 1);
    var orbita = 1 - esfera - marca, pulso = 1 + .038 * sin(t * 2.5);
    ctx.clearRect(0, 0, 272, 272);
    ctx.globalCompositeOperation = 'lighter';
    for (var i = 0; i < puntos.length; i++) {
      var p = puntos[i], x = 0, y = 0, brillo = 0, a;
      if (esfera) {
        a = p.angulo + t * (.5 + .18 * p.fase);
        var z = p.r * sin(a), r = (109 - 20 * Math.min(1, t / 5)) * (.86 + .2 * p.fase + .04 * sin(3 * a - t));
        x = esfera * r * p.r * cos(a);
        y = esfera * r * (.92 * p.y + .392 * z);
        brillo = esfera * (.54 + .4 * (.92 * z - .392 * p.y));
      }
      if (orbita) {
        a = p.angulo + t * 1.15 + p.anillo * 2;
        var giro = p.anillo * pi / 3 + .39 * t;
        var u = (101 + p.fase * 8) * cos(a), v = (28 + 7 * cos(t + p.anillo)) * sin(a);
        x += orbita * (u * cos(giro) - v * sin(giro));
        y += orbita * (u * sin(giro) + v * cos(giro));
        brillo += orbita * (.58 + .35 * sin(a));
      }
      if (marca) {
        x += marca * (p.sx * pulso + 2 * sin(2 * t + p.angulo));
        y += marca * (p.sy * pulso + 2 * cos(2 * t + p.angulo));
        brillo += marca * (.64 + .22 * cos(p.sy * .05 - t * 2.9));
      }
      ctx.globalAlpha = brillo;
      var luzActual = p.fase > .83 + marca * .13 ? 2 : (p.fase > .57 ? 1 : 0);
      ctx.drawImage(luces[luzActual], 136 + x - p.tam / 2, 136 + y - p.tam / 2, p.tam, p.tam);
    }
  }

  function pintar(i, texto, valor) {
    if (visible !== texto) { el('player-loading-text').textContent = texto; visible = texto; }
    if (anterior === valor) return;
    anterior = valor;
    el('player-percent').textContent = valor + '\u2009%';
    el('orbita-progreso').setAttribute('aria-valuenow', String(valor));
    for (var j = 0; j < 3; j++) {
      var parte = j < i ? 1 : j > i ? 0 : valor / 100;
      if (tiempos === directo) parte = (valor - tramos[j]) / (tramos[j + 1] - tramos[j]);
      el('orbita-' + j).style.transform = 'scaleX(' + Math.min(1, Math.max(0, parte)) + ')';
    }
  }

  function actualizar() {
    if (paso < 0) return;
    var ahora = Date.now(), ms = Math.max(0, ahora - inicio);
    if (logro && ms < 460) pintar(paso - 1, logro, 100);
    else {
      // Al llegar a la mediana se ralentiza. Solo el evento real completa el tramo.
      var ratio = ms / referencia;
      var estimado = ratio < 1 ? 80 * ratio : 98 - 18 / ratio;
      if (tiempos === directo) estimado = Math.max(anterior || 0, base + (meta - base) * estimado / 100);
      pintar(paso, titulo, Math.floor(estimado));
    }
    if (ctx && !document.hidden && (movimiento || forma !== paso)) {
      try { dibujar(ahora); } catch (error) {
        // Algunos Tizen pierden el lienzo al reservar memoria para el video.
        ctx = null;
        el('player-loading-modal').className = 'loading-modal orbita sin-lienzo';
      }
    }
  }

  function etapa(i, texto, hito, enVivo) {
    var ahora = Date.now();
    if (paso < 0) {
      tiempos = enVivo ? directo : cine;
      anterior = null;
      try { preparar(); } catch (error) { ctx = null; }
      movimiento = ctx && !(window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches);
      origen = ahora;
      forma = i;
    } else if (tiempos === directo && i === paso) {
      // Un cambio de texto no reinicia la animación ni el porcentaje.
      titulo = texto; actualizar(); return;
    } else if ((hito || tiempos === directo) && i === paso + 1) registrar(ahora - inicio);
    if (tiempos === directo) {
      // Al volver a los anillos por un reintento solo se reparte lo que queda.
      base = Math.max(tramos[i], anterior || 0);
      meta = base < tramos[i + 1] ? tramos[i + 1] : base + (100 - base) / 3;
    }
    formaInicial = forma;
    cambio = inicio = ahora;
    paso = i; titulo = texto; logro = hito;
    referencia = mediana(i);
    anterior = visible = null;
    if (!movimiento) forma = -1;
    el('player-loading-modal').className = 'loading-modal orbita' + (ctx ? '' : ' sin-lienzo');
    actualizar();
    if (!timer) timer = window.setInterval(actualizar, movimiento ? 40 : 150);
  }

  function cerrar(reproduciendo) {
    if (paso < 0) return;
    if (reproduciendo && paso === 2) {
      registrar(Date.now() - inicio);
      pintar(2, titulo, 100);
    }
    window.clearInterval(timer);
    timer = null;
    paso = -1;
  }

  window.OrbitaTV = { etapa: etapa, cerrar: cerrar, particulas: particulas };
})();
