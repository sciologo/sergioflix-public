"use strict";
const el = id => document.getElementById(id);
let busy = false;
function notify(message, error = false) {
  el("status").textContent = message;
  el("status").classList.toggle("error", error);
}
function connected(ok) {
  el("pair").hidden = ok;
  el("remote").hidden = el("tools").hidden = !ok;
}
async function request(path, body) {
  const response = await fetch(path, {
    method: body ? "POST" : "GET",
    headers: {"Content-Type":"application/json", "X-API-Key":localStorage.keyLuna || ""},
    body: body ? JSON.stringify(body) : undefined
  });
  const data = await response.json();
  if (response.status === 401) {
    localStorage.removeItem("keyLuna");
    connected(false);
  }
  if (!response.ok) throw new Error(data.detail || "No se pudo completar la operación.");
  return data;
}
async function run(action) {
  if (busy) return;
  busy = true;
  document.body.classList.add("busy");
  const waiting = action === "vincular" ? "Acepta Luna Remote en el televisor." : "Conectando…";
  el("stop").hidden = action !== "buscar";
  notify(action === "buscar" ? "Escribiendo… Si aparece un anuncio, pulsa Detener envío." : waiting);
  // No registrar consultas, códigos ni claves.
  console.info("Luna", action);
  try {
    if (action === "pair") {
      const data = await request("/pair", {pin:el("pin").value});
      el("pin").value = "";
      localStorage.keyLuna = data.key;
      action = "load";
    }
    if (action === "load") {
      const data = await request("/devices");
      el("tv").innerHTML = "";
      data.tvs.forEach(name => el("tv").add(new Option(name, name)));
      if (data.tvs.includes(localStorage.lastTV)) el("tv").value = localStorage.lastTV;
      el("ai").hidden = !data.ai;
      connected(true);
      notify("Elige la pantalla que ves en YouTube antes de buscar.");
      return;
    }
    const text = ["buscar", "interpretar"].includes(action) ? el("q").value.trim() : "";
    if (!text && ["buscar", "interpretar"].includes(action)) throw new Error("Indica qué quieres buscar.");
    const data = await request("/command", {tv:el("tv").value, action, text, mode:el("mode").value});
    if (data.next) el("mode").value = data.next;
    if (data.suggestion) {
      el("q").value = data.suggestion;
      notify("Revisa la propuesta y pulsa Buscar en TV.");
    } else notify(data.message);
  } catch (err) {
    notify(err instanceof TypeError ? "Sin conexión. Revisa el servidor Luna." : err.message, true);
  } finally {
    el("stop").hidden = true;
    busy = false;
    document.body.classList.remove("busy");
  }
}
el("stop").onclick = async () => {
  try {
    await request("/command", {action:"detener", tv:el("tv").value});
  } catch (err) {notify("No se pudo detener el envío.", true);}
};
el("pair").onsubmit = event => {event.preventDefault(); run("pair");};
el("search").onsubmit = event => {event.preventDefault(); el("q").blur(); run("buscar");};
el("tv").onchange = () => {
  localStorage.lastTV = el("tv").value;
  el("mode").value = "normal";
  notify("");
};
document.querySelectorAll("[data-action]").forEach(button => {
  button.onclick = () => run(button.dataset.action);
});
// La app Android entrega únicamente el resultado final del dictado.
window.dictation = (text, missing) => {
  if (!text.trim()) return notify(missing ? "Instala un reconocedor de voz o usa el dictado del teclado." : "Dictado cancelado.", true);
  el("q").value = text;
  run("buscar");
};
if (!navigator.userAgent.includes("LunaRemote/1")) {
  el("mic").hidden = true;
  el("hint").textContent = "Usa el micrófono del teclado o la app Android para dictar.";
}
if (localStorage.keyLuna) run("load");
else connected(false);
