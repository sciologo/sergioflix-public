/* La hora sigue el reloj local de la TV. El pronóstico es opcional y nunca bloquea el mando. */
(function () {
  'use strict';
  var days = ['Domingo', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado'];
  var months = [
    'enero',
    'febrero',
    'marzo',
    'abril',
    'mayo',
    'junio',
    'julio',
    'agosto',
    'septiembre',
    'octubre',
    'noviembre',
    'diciembre'
  ];
  var key = 'orbita.temuco.1',
    sample = null,
    timer,
    busy = false;
  function el(id) {
    return document.getElementById(id);
  }
  function digits(n) {
    return (n < 10 ? '0' : '') + n;
  }
  function clock() {
    var now = new Date();
    document.querySelector('time').textContent = digits(now.getHours()) + ':' + digits(now.getMinutes());
    el('date').innerHTML =
      days[now.getDay()] + '<span>' + now.getDate() + ' de ' + months[now.getMonth()] + '</span>';
  }
  function valid(d) {
    return (
      d &&
      typeof d.temperature_2m === 'number' &&
      Math.abs(d.temperature_2m) < 70 &&
      typeof d.weather_code === 'number' &&
      typeof d.time === 'number' &&
      Math.abs(Date.now() - d.time * 1000) < 3600000
    );
  }
  function description(code) {
    if (code <= 3)
      return ['Despejado', 'Mayormente despejado', 'Parcialmente nublado', 'Nublado'][code] || 'Variable';
    if (code < 50) return 'Niebla';
    if (code < 60) return 'Llovizna';
    if (code < 70) return 'Lluvia';
    if (code < 80 || code === 85 || code === 86) return 'Nieve';
    return code < 95 ? 'Chubascos' : 'Tormenta';
  }
  function display(cached) {
    var ok = valid(sample);
    el('icono').style.visibility = ok ? 'visible' : 'hidden';
    el('temp').textContent = ok ? Math.round(sample.temperature_2m) + '°' : '';
    el('credito').hidden = !ok;
    if (!ok) {
      el('detalle').textContent = 'Clima no disponible';
      return;
    }
    var code = sample.weather_code,
      day = sample.is_day,
      when = new Date(sample.time * 1000);
    el('detalle').textContent = cached
      ? 'Último dato · ' + digits(when.getHours()) + ':' + digits(when.getMinutes())
      : description(code);
    el('sol').style.display = day && code < 3 ? '' : 'none';
    el('luna').style.display = !day && code < 3 ? '' : 'none';
    el('nube').style.display = code ? '' : 'none';
    el('lluvia').style.display = code >= 50 && (code < 70 || code >= 80) ? '' : 'none';
  }
  function update() {
    clearTimeout(timer);
    if (document.hidden || busy) return;
    busy = true;
    var xhr = new XMLHttpRequest();
    function finish(data) {
      busy = false;
      if (valid(data)) {
        sample = data;
        try {
          localStorage.setItem(key, JSON.stringify(data));
        } catch (error) {
          /* Solo memoria. */
        }
      }
      display(!valid(data));
      if (!document.hidden) timer = setTimeout(update, valid(data) ? 900000 : 180000);
    }
    xhr.onload = function () {
      var data;
      try {
        if (xhr.status === 200) data = JSON.parse(xhr.responseText).current;
      } catch (error) {
        /* Respuesta incompleta. */
      }
      finish(data);
    };
    xhr.ontimeout = xhr.onerror = function () {
      finish(null);
    };
    try {
      xhr.open(
        'GET',
        'https://api.open-meteo.com/v1/forecast?latitude=-38.7359&longitude=-72.5904&current=temperature_2m,weather_code,is_day&timeformat=unixtime',
        true
      );
      xhr.timeout = 12000;
      xhr.send();
    } catch (error) {
      finish(null);
    }
  }
  try {
    sample = JSON.parse(localStorage.getItem(key));
  } catch (error) {
    /* Sin caché. */
  }
  if (valid(sample)) display(true);
  clock();
  setInterval(function () {
    if (!document.hidden) clock();
  }, 10000);
  document.addEventListener(
    'visibilitychange',
    function () {
      clearTimeout(timer);
      if (!document.hidden) {
        clock();
        update();
      }
    },
    false
  );
  update();
})();
