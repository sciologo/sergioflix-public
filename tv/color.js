(function () {
    "use strict";
    var panel = document.getElementById("panel");
    var label = document.getElementById("label");
    var start = document.getElementById("start");
    var index = 0, timer;
    // Todos los grises tienen canales RGB idénticos.
    var patterns = [
        null,
        ["Gris medio · Busca manchas o un tinte general", ["808080"]],
        ["Blanco · Compara el centro y las esquinas", ["ffffff"]],
        ["Gris oscuro · Observa las sombras", ["303030"]],
        ["Escala de grises · Busca tonos azules en cada franja",
            ["000000","202020","404040","606060","808080","a0a0a0","c0c0c0","e0e0e0","ffffff"]],
        ["Blanco · Amarillo · Cian · Verde · Magenta · Rojo · Azul · Negro",
            ["ffffff","ffff00","00ffff","00ff00","ff00ff","ff0000","0000ff","000000"]]
    ];

    function move(step) {
        var colors, i, strip;
        clearTimeout(timer);
        index = (index + step + patterns.length) % patterns.length;
        while (document.body.lastChild.nodeName === "I") {
            document.body.removeChild(document.body.lastChild);
        }
        panel.hidden = index !== 0;
        label.hidden = index === 0;
        if (!index) {
            start.focus();
            return;
        }
        colors = patterns[index][1];
        for (i = 0; i < colors.length; i++) {
            strip = document.createElement("i");
            strip.style.left = (100 * i / colors.length) + "%";
            strip.style.right = (100 * (colors.length - i - 1) / colors.length) + "%";
            strip.style.backgroundColor = "#" + colors[i];
            document.body.appendChild(strip);
        }
        label.textContent = (index + 1) + "/6   " + patterns[index][0];
        timer = setTimeout(function () { label.hidden = true; }, 2000);
    }

    document.onclick = function () { move(1); };
    document.onkeydown = function (event) {
        var key = event.keyCode;
        if (key === 37 || key === 39 || key === 13) {
            event.preventDefault();
            if (!event.repeat) { move(key === 37 ? -1 : 1); }
        }
    };
    start.focus();
}());
