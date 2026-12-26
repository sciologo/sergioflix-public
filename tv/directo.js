/* Ventana de TV para Tizen. Sin reproducción previa ni peticiones por pulsación. */
(function (global) {
  'use strict';
  function el(id) { return document.getElementById(id); }
  var marks = {
    'TVN.cl': ['TVN.svg', 'red'], 'ChileVision.cl': ['Chilevision.svg', 'pink', 'Chilevisión'],
    'Canal13.cl': ['Canal13.svg', 'orange'], 'Mega.cl': ['Mega.svg', 'purple'],
    'CNNenEspanol.us': ['CNNenEspanol.us.png', 'ruby', 'CNN en Español'],
    'LaRed.cl': ['LaRed.svg', 'teal'], 'TVPlus.cl': ['TVPlus.cl.png', 'blue'],
    'TVChile.cl': ['TVChile.svg', 'ruby'], 'NTV.cl': ['NTV.svg', 'purple'],
    '24Horas.cl': ['24horas.png', 'red'], 'UCVTV.cl': ['UCVTV.cl.png', 'gold'],
    'TVU.cl': ['TVU.cl.png', 'blue'], 'TyCSports.ar': ['TyCSports.ar.png', 'blue'],
    'FIFAPlus.uk': ['FIFAPlus.uk.svg', 'teal'], 'PlutoTVFutbol.us': ['PlutoTVFutbol.us.png', 'purple']
  };
  var countries = { CL:'Chile', US:'Estados Unidos', AR:'Argentina', MX:'México', ES:'España',
    PE:'Perú', VE:'Venezuela', BR:'Brasil', CO:'Colombia', EC:'Ecuador', CR:'Costa Rica', BO:'Bolivia',
    UK:'Reino Unido', GB:'Reino Unido', PY:'Paraguay', UY:'Uruguay', DO:'República Dominicana',
    FR:'Francia', PA:'Panamá', DE:'Alemania', SV:'El Salvador', GT:'Guatemala', HN:'Honduras',
    CU:'Cuba', NI:'Nicaragua', PR:'Puerto Rico', IT:'Italia', CA:'Canadá', PT:'Portugal' };
  var genres = { general:'General', news:'Noticias', sports:'Deportes', music:'Música', kids:'Infantil',
    culture:'Cultura', public:'Televisión pública', movies:'Cine', series:'Series', religious:'Religión',
    education:'Educación', animation:'Animación', entertainment:'Entretenimiento', travel:'Viajes',
    documentary:'Documentales', outdoor:'Aire libre', legislative:'Legislativo', science:'Ciencia',
    lifestyle:'Estilo de vida', business:'Economía', weather:'Tiempo', comedy:'Comedia', classic:'Clásicos' };
  var colors = ['blue', 'teal', 'purple', 'ruby', 'gold'];
  function brand(c) { return marks[c.id] || []; }
  function name(c) { return brand(c)[2] || c.name; }
  function country(c) { return countries[c.country] || c.country || 'Internacional'; }
  function genre(c) { return genres[(c.categories || [])[0]] || 'Televisión'; }

  function node(tag, cls, parent, text) {
    var element = document.createElement(tag);
    element.className = cls;
    if (text) element.textContent = text;
    parent.appendChild(element);
    return element;
  }

  // Siempre conservar el nombre debajo de la tarjeta si el proveedor rechaza el logo.
  function logo(parent, c) {
    var file = brand(c)[0], src = file ? 'senales/' + file : c.logo;
    var fallback = node('span', 'initials', parent, name(c).slice(0, 3).toUpperCase());
    if (!src) return;
    var image = node('img', file && !/^(Mega|UCVTV|TVU|Pluto|FIFA)/.test(file) ? 'white' : '', parent);
    image.alt = ''; image.hidden = true;
    image.onload = function () { fallback.hidden = true; image.hidden = false; };
    image.src = src;
  }

  global.SergioTV = function (state, api, escape, play, nav) {
    var guide = false, button = false, channels = {}, offset = 0;
    var nextFetch = 0, pending = false, lastMinute = -1, lastBadge = '', revision = 0;
    var priorRows, lastWindow = '', focused = null, displayed = [], pointerStart = null;
    var lastGroup = '', tiles = {};
    function now() { return Math.floor((Date.now() + offset) / 1000); }
    function active() { return state.section === 'tv' && state.screen === 'home' && !state.assistantOpen; }
    function programme(c) {
      var list = channels[c.id] || [], t = now();
      for (var i = 0; i < list.length; i++) {
        var p = list[i];
        if (p.start > t) break;
        if (t < p.end) {
          var next = list[i + 1];
          return { current:p, next:next && next.start === p.end ? next : null,
            percent:Math.min(100, Math.max(0, (t - p.start) * 100 / (p.end - p.start))),
            remaining:Math.ceil((p.end - t) / 60) };
        }
      }
      return null;
    }
    function refresh() {
      if (pending || Date.now() < nextFetch) return;
      pending = true;
      api('tv/guide', 'GET', null, function (data) {
        pending = false;
        if (data.channels && data.now) {
          offset = data.now * 1000 - Date.now(); channels = data.channels; revision++;
        }
        // La primera respuesta puede llegar mientras el PC renueva la caché.
        nextFetch = Date.now() + (data.updating ? 3000 : data.channels ? 900000 : 300000);
        if (active()) draw();
      }, function () { pending = false; nextFetch = Date.now() + 300000; });
    }
    function tick() {
      if (!active() || document.hidden) return;
      if (Math.floor(now() / 60) !== lastMinute) draw();
      refresh();
    }
    function bar(parent, p) {
      var line = node('div', 'rail', parent);
      node('i', '', line).style.width = p.percent.toFixed(2) + '%';
    }
    function feature(c) {
      var p = programme(c), title = p ? p.current.title : name(c);
      var panel = el(guide ? 'tv-info' : 'tv-feature');
      var label = p ? name(c) : country(c);
      var long = title.length > (guide ? 22 : 24);
      var off = p && /fuera del aire/i.test(title);
      panel.innerHTML = '<div class="eyebrow"><span class="live">' + (off ? 'TV' : 'En vivo') +
        '</span><span>' + escape(label) + '</span>' +
        (guide || !p ? '' : '<span class="country">' + escape(country(c)) + '</span>') +
        '</div><h1 class="' + (long ? 'long' : '') + '">' + escape(title) + '</h1>';
      if (p) {
        var hours = node('div', 'hours', panel);
        node('span', '', hours, p.current.from);
        bar(hours, p);
        node('span', '', hours, p.current.until);
        node('span', 'remaining', hours, 'Quedan ' + p.remaining + ' min');
        if (!guide && p.next) {
          var next = node('div', 'next', panel);
          node('span', '', next, 'A continuación   ›');
          node('b', '', next, p.next.title);
        }
      } else node('div', 'next', panel, genre(c) + '  ·  Señal en directo');
      if (guide && lastBadge !== c.id) {
        lastBadge = c.id; el('tv-logo').innerHTML = ''; logo(el('tv-logo'), c);
      }
    }
    function point(r, i, pointer) {
      if (state.screen !== 'home' || state.section !== 'tv') return;
      pointerStart = pointer && r === state.row ? firstIndex(state.rows[r]) : null;
      var fromNav = state.homeZone !== 'rows';
      button = false; state.homeZone = 'rows'; state.row = r; state.column = i;
      if (fromNav) nav();
      draw();
    }
    function entry(host, r, i, cls) {
      var item = node('button', cls, host);
      item.onclick = function () { point(r, i, true); play(); };
      item.onmousemove = function () {
        // No desplazar la fila bajo el puntero ni subir una vista previa al pasar sobre ella.
        if (r === state.row && (button || i !== state.column || state.homeZone !== 'rows')) point(r, i, true);
      };
      if (r === state.row) displayed[i] = item;
      return item;
    }
    // La segunda tira ofrece señales distintas de los favoritos sin recortar el catálogo.
    function preview(row) {
      var ids = ['LaRed.cl', 'TVPlus.cl', 'TVChile.cl', '24Horas.cl', 'NTV.cl', 'UCVTV.cl', 'TVU.cl'];
      var picks = [];
      if (row.title === 'TV nacional') {
        row.items.forEach(function (item, i) {
          var index = ids.indexOf(item.id);
          if (index >= 0) picks[index] = i;
        });
        picks = picks.filter(function (i) { return i !== undefined; });
      }
      for (var i = 0; i < row.items.length && picks.length < 7; i++) {
        if (picks.indexOf(i) < 0) picks.push(i);
      }
      return picks;
    }
    function strip(host, r, lower, previous) {
      var row = state.rows[r];
      if (!row) return;
      var heading = node('div', 'rowhead', host);
      node('h2', '', heading, row.title);
      var count = node('span', 'count', heading, row.items.length + ' canales');
      if (!lower) count.id = 'tv-row-count';
      var cards = node('div', lower ? 'tiles lower' : 'tiles', host);
      var picks = lower ? preview(row) : null, first = lower ? 0 : firstIndex(row);
      var length = lower ? picks.length : Math.min(5, row.items.length - first);
      for (var j = 0; j < length; j++) {
        var i = lower ? picks[j] : first + j, key = r + '/' + i;
        if (previous[key]) {
          tiles[key] = previous[key];
          cards.appendChild(previous[key]);
          if (!lower) displayed[i] = previous[key];
          continue;
        }
        var c = row.items[i].raw, p = programme(c);
        var tile = tiles[key] = entry(cards, r, i, 'tile');
        var art = node('div', 'art ' + (brand(c)[1] || colors[i % colors.length]), tile);
        logo(art, c);
        if (p && !lower) bar(art, p);
        node('strong', '', tile, name(c));
        node('small', '', tile, p ? p.current.title : country(c) + ' · ' + genre(c));
      }
    }
    function firstIndex(row) {
      if (pointerStart !== null && state.column >= pointerStart && state.column < pointerStart + 5 &&
          pointerStart <= Math.max(0, row.items.length - 5)) return pointerStart;
      return Math.max(0, Math.min(row.items.length - 5, state.column - 3));
    }
    function tab(row, r) {
      var b = node('button', r === state.row ? 'chosen' : '', el('tv-tabs'), row.title);
      b.onclick = function () { point(r, row.columna || 0); };
    }
    function table(row, previous) {
      el('tv-tabs').innerHTML = '';
      state.rows.forEach(tab);
      var start = firstIndex(row), end = Math.min(row.items.length, start + 5);
      var any = row.items.slice(start, end).some(function (item) { return programme(item.raw); });
      el('tv-columns').innerHTML = '<span>Canal</span>' + (any ?
        '<span>Ahora</span><span>A continuación</span>' : '<span>Categoría</span><span>Señal</span>');
      var host = el('tv-lines'); host.innerHTML = '';
      for (var i = start; i < end; i++) {
        var c = row.items[i].raw, p = programme(c);
        // Sólo las filas sin horarios cambian de formato al cambiar de ventana.
        var key = i + '/' + (p || any ? 'time' : 'signal');
        if (previous[key]) {
          displayed[i] = tiles[key] = previous[key];
          host.appendChild(previous[key]);
          continue;
        }
        var line = tiles[key] = entry(host, state.row, i, 'channel');
        var channel = node('div', 'name', line);
        logo(channel, c); node('b', '', channel, name(c));
        var left = node('div', '', line), right = node('div', '', line);
        if (p) {
          node('strong', '', left, p.current.title);
          node('small', '', left, p.current.from + ' – ' + p.current.until);
          node('strong', '', right, p.next ? p.next.title : '—');
          if (p.next) node('small', '', right, p.next.from);
        } else {
          node('strong', '', left, any ? 'Sin programación' : genre(c));
          node('small', '', left, country(c));
          node('strong', '', right, any ? '—' : 'Ver en vivo');
        }
      }
    }
    function draw() {
      var row = state.rows[state.row];
      if (!row || !row.items[state.column]) return;
      row.columna = state.column;
      lastMinute = Math.floor(now() / 60);
      var group = [guide, state.row, lastMinute, revision].join('/');
      var id = group + '/' + firstIndex(row);
      el('tv-cover').hidden = guide; el('tv-guide').hidden = !guide;
      // Sólo montar la ventana visible. Dentro de ella se mueve el foco y cambia el texto.
      if (priorRows !== state.rows || id !== lastWindow) {
        // Reutilizar las tarjetas que siguen visibles al avanzar, incluidos sus logos.
        var previous = priorRows === state.rows && group === lastGroup ? tiles : {};
        tiles = {}; lastGroup = group; lastWindow = id; priorRows = state.rows; displayed = [];
        if (guide) table(row, previous);
        else {
          var host = el('tv-strips'); host.innerHTML = '';
          strip(host, state.row, false, previous); strip(host, state.row + 1, true, previous);
        }
      }
      if (focused) focused.className = focused.className.replace(' focus', '');
      focused = displayed[state.column];
      if (focused && !button && state.homeZone === 'rows') focused.className += ' focus';
      el('tv-toggle').className = button && state.homeZone === 'rows' ? 'focus' : '';
      el(guide ? 'tv-count' : 'tv-row-count').textContent = (state.column + 1) + ' / ' + row.items.length + (guide ? '' : '   ›');
      feature(row.items[state.column].raw);
    }
    function toggle() {
      guide = !guide; button = false;
      point(state.row, state.column);
      if (guide) api('events', 'POST', { event:'tv_guide_opened' }, function () {}, function () {});
    }
    function key(code, back) {
      if (back && (guide || button)) {
        if (guide) toggle(); else { button = false; draw(); }
        return true;
      }
      if (code === 13) { if (button) toggle(); else play(); return true; }
      if (button) {
        if (code === 38) { button = false; state.homeZone = 'nav'; state.nav = 6; nav(); return true; }
        else if (code !== 40 && code !== 37 && code !== 39) return false;
        button = false; draw(); return true;
      }
      if (!guide && code === 38 && state.row === 0) { button = true; draw(); return true; }
      if (!guide && code === 37 && !state.column) return false; // Acceso al asistente.
      var dr = guide ? (code === 39) - (code === 37) : (code === 40) - (code === 38);
      var dc = guide ? (code === 40) - (code === 38) : (code === 39) - (code === 37);
      if (!dr && !dc) return false;
      var next = state.rows[state.row + dr];
      if (next && dr) {
        var initial = !guide && dr > 0 ? preview(next)[0] : 0;
        point(state.row + dr, next.columna === undefined ? initial : next.columna);
      }
      else if (dc && next && next.items[state.column + dc]) point(state.row, state.column + dc);
      return true;
    }
    el('tv-toggle').onclick = el('tv-close').onclick = toggle;
    el('tv-watch').onclick = function () { point(state.row, state.column, true); play(); };
    return { draw:draw, tick:tick, key:key, reset:function () {
      guide = button = false; lastWindow = ''; lastBadge = ''; priorRows = null; pointerStart = null;
    }};
  };
})(window);
