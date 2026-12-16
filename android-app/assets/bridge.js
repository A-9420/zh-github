(function () {
  if (!window.AndroidBridge) return;
  var CHUNK = 512 * 1024;
  window.download = async function (blob, name) {
    try {
      if (!window.AndroidBridge.beginSave(name || '文件', blob.type || 'application/octet-stream')) {
        if (window.toast) window.toast('保存失败：无法创建文件');
        return;
      }
      for (var off = 0; off < blob.size; off += CHUNK) {
        var u8 = new Uint8Array(await blob.slice(off, off + CHUNK).arrayBuffer());
        var s = '';
        for (var i = 0; i < u8.length; i++) s += String.fromCharCode(u8[i]);
        window.AndroidBridge.writeChunk(btoa(s));
        if (window.toast) window.toast('正在保存 ' + Math.round(Math.min(off + CHUNK, blob.size) / blob.size * 100) + '%', 600);
      }
      var p = window.AndroidBridge.finishSave();
      if (window.toast) window.toast('已保存到 ' + p, 4000);
    } catch (e) {
      try { window.AndroidBridge.finishSave(); } catch (_) {}
      if (window.toast) window.toast('保存失败：' + ((e && e.message) || e), 4000);
    }
  };

  /* 安卓 WebView 不支持 webkitdirectory（整目录选择），改走多选文件并给中文提示 */
  document.addEventListener('click', function (e) {
    var el = e.target;
    var btn = el && el.closest ? el.closest('#btnPickDir') : null;
    if (!btn) return;
    e.preventDefault();
    e.stopPropagation();
    if (window.toast) window.toast('安卓端不支持整个文件夹选择，请用「选择文件」多选', 3200);
    var f = document.getElementById('inpFile');
    if (f) f.click();
  }, true);
})();
