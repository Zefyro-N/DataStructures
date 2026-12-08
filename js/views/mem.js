/* ============================================================
 * views/mem.js —— 物理存储视图（内存中的真实样子）
 *
 * 三块内容：
 *   ① 栈区变量（指针变量 / 下标变量）—— 带自己的地址
 *   ② 数据区内存块 —— 按地址升序排列，块与块之间的空隙标注为「空闲」
 *   ③ 指针箭头 —— 由 DOM 实测位置后叠加 SVG 曲线
 *
 * 教学核心：顺序存储的块首尾相接（连续），链式存储的块之间夹着空闲
 * 空隙（离散）；指针域里存的是「地址值」，箭头只是这个地址的可视化。
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  var CELL_W = 46;
  var ARROW_COLOR = {
    next: 'a-next', prior: 'a-prior', lchild: 'a-lchild', rchild: 'a-rchild',
    parent: 'a-parent', cur: 'a-cur', thread: 'a-thread'
  };

  function cellHtml(b, c, i) {
    var cls = 'cell k-' + c.k + (c.state && c.state !== 'normal' ? ' st-' + c.state : '');
    var val = (c.v == null || c.v === '') ? '·' : String(c.v);
    var isNull = /^(NULL|Λ|—|·|0)$/.test(val) && (c.k === 'next' || c.k === 'prior' ||
      c.k === 'lchild' || c.k === 'rchild' || c.k === 'parent' || c.k === 'firstarc' || c.k === 'nextarc');
    var inner = '<span class="cv' + (isNull ? ' null' : '') + '">' + D.esc(val) + '</span>';
    if (c.flag) inner += '<span class="cflags">' + D.esc(c.flag) + '</span>';
    var idAttr = c.id ? ' data-id="' + D.esc(c.id) + '"' : '';
    return { html: '<div class="' + cls + '" data-cell="' + D.esc(b.id) + ':' + i + '"' + idAttr + '>' + inner + '</div>', cls: cls };
  }

  function blockHtml(b) {
    var cols = b.cols || 0;
    var cellsHtml = '';
    var perCell = !!b.perCellAddr;

    for (var i = 0; i < b.cells.length; i++) {
      var r = cellHtml(b, b.cells[i], i);
      var addr = b.addr + i * (b.step || 4);
      if (perCell) {
        cellsHtml += '<div class="cellwrap">' + r.html +
          '<div class="cell-addr">' + D.hex(addr) + '</div></div>';
      } else {
        cellsHtml += r.html;
      }
    }
    var style = cols ? ' style="display:grid;grid-template-columns:repeat(' + cols + ',' + CELL_W + 'px)"' : '';
    var h = '<div class="memblk st-' + (b.state || 'normal') + '" data-id="' + D.esc(b.id) + '" data-addr="' +
      D.hex(b.addr) + '">';
    h += '<div class="blk-cells"' + style + '>' + cellsHtml + '</div>';
    if (!perCell) h += '<div class="blk-addr">地址 ' + D.hex(b.addr) + '</div>';
    if (b.tag) h += '<div class="blk-tag">' + D.esc(b.tag) + '</div>';
    h += '</div>';
    return h;
  }

  function varHtml(v) {
    var isNull = /^(NULL|Λ|—|·)$/.test(String(v.value));
    return '<div class="var st-' + (v.state || 'normal') + '" data-id="var:' + D.esc(v.name) + '">' +
      '<span class="vname">' + D.esc(v.name) + '</span>' +
      (v.type ? '<span class="vtype">' + D.esc(v.type) + '</span>' : '') +
      '<span class="vval' + (isNull ? ' is-null' : '') + '">' + D.esc(v.value == null ? '—' : v.value) + '</span>' +
      (v.addr ? '<span class="vaddr">' + D.hex(v.addr) + '</span>' : '') +
      '</div>';
  }

  var MemView = {
    el: null,
    svg: null,

    init: function (el) { this.el = el; },

    render: function (snap) {
      if (!snap) return;
      var vars = snap.vars || [];
      var blocks = (snap.blocks || []).slice().sort(function (a, b) { return a.addr - b.addr; });

      var h = '';

      if (vars.length) {
        h += '<div class="mem-sec"><div class="mem-sec-title">栈区 · 变量</div><div class="vars">';
        for (var i = 0; i < vars.length; i++) h += varHtml(vars[i]);
        h += '</div></div>';
      }

      h += '<div class="mem-sec"><div class="mem-sec-title">数据区 · 按地址升序</div>' +
        '<div class="mem-legend">' +
        '<span><i class="lg lg-data"></i>数据域</span>' +
        '<span><i class="lg lg-ptr"></i>指针/游标域</span>' +
        '<span><i class="lg lg-idx"></i>下标/标志域</span>' +
        '<span><i class="lg lg-free"></i>空闲或已释放</span>' +
        '</div><div class="mem-flow">';
      var prevEnd = null;
      for (var k = 0; k < blocks.length; k++) {
        var b = blocks[k];
        if (prevEnd != null && b.addr > prevEnd) {
          var gapBytes = b.addr - prevEnd;
          h += '<div class="gap" title="' + gapBytes + ' 字节未被本结构占用">' +
            '<span class="g-dots">⋯</span><span>' + gapBytes + 'B</span><span>空闲</span></div>';
        }
        if (prevEnd != null && b.addr < prevEnd) { /* 重叠（不应发生）*/ }
        h += blockHtml(b);
        prevEnd = Math.max(prevEnd == null ? 0 : prevEnd, b.addr + b.cells.length * (b.step || 4));
      }
      h += '</div></div>';
      h += '<svg class="arrow-layer" id="arrowLayer"></svg>';

      this.el.innerHTML = h;
      this.svg = this.el.querySelector('#arrowLayer');
      var self = this;
      requestAnimationFrame(function () { self.drawArrows(snap); self.bindHover(); });
    },

    /* ---------------- 箭头 ---------------- */
    drawArrows: function (snap) {
      var svg = this.svg, host = this.el;
      if (!svg || !host) return;
      var base = host.getBoundingClientRect();
      var W = host.scrollWidth || host.clientWidth;
      var H = host.scrollHeight || host.clientHeight;
      svg.setAttribute('width', W);
      svg.setAttribute('height', H);
      svg.setAttribute('viewBox', '0 0 ' + W + ' ' + H);

      var defs = '<defs>';
      var colors = {
        'a-next': '#3b6ef0', 'a-prior': '#d1477a', 'a-lchild': '#0f8f74', 'a-rchild': '#d97706',
        'a-parent': '#7c4dd6', 'a-cur': '#0f8f74', 'a-thread': '#7c4dd6', 'a-var': '#d92b4b'
      };
      for (var c in colors) {
        defs += '<marker id="mk-' + c + '" viewBox="0 0 8 7" refX="7" refY="3.5" ' +
          'markerWidth="8" markerHeight="7" orient="auto-start-reverse">' +
          '<path d="M0,0 L8,3.5 L0,7 z" fill="' + colors[c] + '"/></marker>';
      }
      defs += '</defs>';

      function rectOf(sel) {
        var n = host.querySelector(sel);
        if (!n) return null;
        var r = n.getBoundingClientRect();
        return { l: r.left - base.left, t: r.top - base.top, r: r.right - base.left, b: r.bottom - base.top, w: r.width, h: r.height };
      }

      var body = '';
      var lane = 0;

      function arrow(fromR, toR, cls, dim) {
        if (!fromR || !toR) return;
        var marker = cls;
        var fc = { x: (fromR.l + fromR.r) / 2, y: (fromR.t + fromR.b) / 2 };
        var tc = { x: (toR.l + toR.r) / 2, y: (toR.t + toR.b) / 2 };
        var dx = tc.x - fc.x, dy = tc.y - fc.y;
        var sx, sy, ex, ey, c1x, c1y, c2x, c2y;
        if (Math.abs(dx) >= Math.abs(dy)) {
          sx = dx > 0 ? fromR.r : fromR.l;
          sy = fc.y;
          ex = dx > 0 ? toR.l - 1 : toR.r + 1;
          ey = tc.y;
          var mx = (sx + ex) / 2;
          c1x = mx; c1y = sy; c2x = mx; c2y = ey;
        } else {
          sx = fc.x;
          sy = dy > 0 ? fromR.b : fromR.t;
          ex = tc.x;
          ey = dy > 0 ? toR.t - 1 : toR.b + 1;
          var my = (sy + ey) / 2;
          c1x = sx; c1y = my; c2x = ex; c2y = my;
        }
        if (Math.abs(ex - sx) < 2 && Math.abs(ey - sy) < 2) return;
        body += '<path class="' + cls + (dim ? ' adim' : '') + '" d="M' + sx + ' ' + sy + ' C' +
          c1x + ' ' + c1y + ',' + c2x + ' ' + c2y + ',' + ex + ' ' + ey +
          '" marker-end="url(#mk-' + marker + ')"/>';
      }

      // ① 指针变量 -> 目标块
      (snap.vars || []).forEach(function (v) {
        if (!v.ref) return;
        var fromR = rectOf('[data-id="var:' + v.name + '"]');
        var toR = rectOf('[data-id="' + v.ref + '"]');
        arrow(fromR, toR, 'a-var', v.state !== 'active');
      });

      // ② 指针域单元格 -> 目标块
      var blocks = snap.blocks || [];
      blocks.forEach(function (b) {
        b.cells.forEach(function (c, i) {
          if (!c.ref) return;
          var fromR = rectOf('[data-cell="' + b.id + ':' + i + '"]');
          var toR = rectOf('[data-id="' + c.ref + '"]') || rectOf('[data-cell="' + c.ref + '"]');
          var cold = c.state !== 'active' && c.state !== 'new' &&
            b.state !== 'active' && b.state !== 'new';
          arrow(fromR, toR, ARROW_COLOR[c.k] || 'a-next', cold);
        });
      });

      svg.innerHTML = defs + body;    },

    /* ---------------- 与逻辑视图联动 ---------------- */
    bindHover: function () {
      var self = this;
      if (this._bound) this.el.removeEventListener('mouseover', this._bound);
      this._bound = function (ev) {
        var t = ev.target.closest ? ev.target.closest('[data-id]') : null;
        if (!t) return;
        var id = t.getAttribute('data-id');
        if (id.indexOf('var:') === 0) { D.LogicView.highlight(null); return; }
        D.LogicView.highlight(id);
      };
      this.el.addEventListener('mouseover', this._bound);
      this.el.addEventListener('mouseleave', function () { D.LogicView.highlight(null); });
    },

    destroy: function () { this.el.innerHTML = ''; }
  };

  D.MemView = MemView;

})();
