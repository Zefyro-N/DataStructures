/* ============================================================
 * views/code.js —— 代码栏
 * 渲染当前结构的 C 代码，并按步骤高亮「正在执行的行」。
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  var KW = /^(typedef|struct|int|void|char|Status|return|if|else|while|for|for\(|new|delete|#define|#include)\b/;

  function escLn(t) {
    var cut = t.indexOf('//');
    if (cut < 0) cut = t.length;
    var code = t.slice(0, cut);
    var cmt = t.slice(cut);
    var html = D.esc(code).replace(/"(?:[^"\\]|\\.)*"/g, '<span class="str">$&</span>');
    if (cmt) html += '<span class="cm">' + D.esc(cmt) + '</span>';
    return html;
  }

  var CodeView = {
    el: null,
    lines: [],

    init: function (ol) {
      this.el = ol;
    },

    setCode: function (lines) {
      this.lines = lines || [];
      var html = '';
      for (var i = 0; i < this.lines.length; i++) {
        var t = this.lines[i];
        var cls = '';
        if (/^\s*\/\//.test(t)) cls = 'cmt';
        else if (KW.test(t.trim())) cls = 'kw';
        html += '<li class="' + cls + '"><span class="ln-txt">' +
          (t.length ? escLn(t) : ' ') + '</span></li>';      }
      this.el.innerHTML = html;
    },

    /** 高亮若干行（1 起） */
    highlight: function (lines) {
      var nodes = this.el.children;
      for (var i = 0; i < nodes.length; i++) nodes[i].className =
        nodes[i].className.replace(/\s*on\b/g, '').replace(/\s*hi2\b/g, '');
      if (!lines || !lines.length) return;
      if (typeof lines === 'number') lines = [lines];
      for (var k = 0; k < lines.length; k++) {
        var li = nodes[lines[k] - 1];
        if (!li) continue;
        li.className = (li.className + ' on').trim();
      }
      // 自动滚动到高亮行（仅当超出可视区）
      var first = nodes[lines[0] - 1];
      if (!first) return;
      var body = this.el.parentNode;
      var top = first.offsetTop, h = first.offsetHeight;
      if (top < body.scrollTop + 8) body.scrollTop = Math.max(0, top - 10);
      else if (top + h > body.scrollTop + body.clientHeight - 8)
        body.scrollTop = top + h - body.clientHeight + 10;
    }
  };

  D.CodeView = CodeView;

})();
