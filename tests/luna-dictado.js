// Prueba sin micrófono ni red. Simula el resultado que Android entrega al WebView.
const fs = require("node:fs");
const vm = require("node:vm");
const assert = require("node:assert/strict");
const path = require("node:path");
const items = {tv:{value:"Sala"},mode:{value:"normal"},q:{value:""}};
const sent = [];
const context = {
  window:{}, localStorage:{}, navigator:{userAgent:"LunaRemote/1"},
  document:{
    getElementById: id => items[id] ||= {classList:{toggle(){}}},
    querySelectorAll: () => [],
    body:{classList:{add(){},remove(){}}}
  },
  fetch: async (url, options) => {
    sent.push([url,JSON.parse(options.body)]);
    return {ok:true, json: async () => ({message:"Enviado"})};
  }
};
vm.runInNewContext(fs.readFileSync(path.join(__dirname,"../luna_remote/web/app.js"),"utf8"),context);
context.window.dictation("",false);
context.window.dictation("",true);
assert.equal(sent.length,0);
context.window.dictation("Música chilena",false);
context.window.dictation("Duplicado",false);
assert.deepEqual(sent,[["/command",{tv:"Sala",action:"buscar",text:"Música chilena",mode:"normal"}]]);
setImmediate(() => {
  items.q.value="  pink floyd ";
  items.q.blur=()=>{};
  items.search.onsubmit({preventDefault(){}});
  assert.equal(sent[1][1].text,"pink floyd");
  console.log("OK: cancelación, dictado, doble envío y texto.");
});
