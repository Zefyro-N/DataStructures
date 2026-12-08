/* ============================================================
 * views/logic.js —— 逻辑结构视图（SVG / 表格）
 * 支持的 kind：
 *   list    水平链式结构（单链表/双向/静态链表/队列）
 *   vlist   垂直结构（栈：自底向上生长）
 *   tree    树（按深度 + 中序次序自动布局）
 *   graph   图（环形布局，有向带箭头）
 *   grid    二维表格（线性表序列 / 矩阵 / 邻接矩阵）
 *   adjlist 邻接表（顶点表 + 边结点链）
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  var COLORS = {
    next: '#3b6ef0', prior: '#d1477a', lchild: '#0f8f74',
    rchild: '#d97706', thread: '#7c4dd6', graph: '#6b7d94',
    dim: '#ccd6e2', hot: '#d92b4b'
  };

  function defs() {
    var s = '<defs>';
    for (var k in COLORS) {
      s += '<marker id="ah-' + k + '" viewBox="0 0 7 6" refX="6.4" refY="3" ' +
        'markerWidth="7" markerHeight="6" orient="auto-start-reverse">' +
        '<path d="M0,0 L7,3 L0,6 z" fill="' + COLORS[k] + '"/></marker>';
    }
    s += '</defs>';
    return s;
  }

  function edPath(cls, d) {
    return '<path class="ed e-' + cls + '" d="' + d + '" marker-end="url(#ah-' + cls + ')"/>';
  }

  function nodeGroup(n) {
    var st = n.state || 'normal';
    var g = '<g data-id="' + D.esc(n.id) + '">';
    if (n.kind === 'null') {
      g += '<rect class="nd-box st-dim" x="' + n.x + '" y="' + n.y + '" width="' + n.w +
        '" height="' + n.h + '" rx="6" fill="none" stroke-dasharray="3 3"/>';
      g += '<text class="nd-null" x="' + (n.x + n.w / 2) + '" y="' + (n.y + n.h / 2) + '">' +
        D.esc(n.label || 'NULL') + '</text>';
    } else if (n.kind === 'circle') {
      g += '<circle class="nd-box st-' + st + '" cx="' + (n.x + n.w / 2) + '" cy="' +
        (n.y + n.h / 2) + '" r="' + (Math.min(n.w, n.h) / 2) + '"/>';
      g += '<text class="nd-txt ' + (st === 'dim' ? 'st-dim' : '') + '" x="' + (n.x + n.w / 2) +
        '" y="' + (n.y + n.h / 2) + '">' + D.esc(n.label) + '</text>';
    } else {
      g += '<rect class="nd-box st-' + st + '" x="' + n.x + '" y="' + n.y + '" width="' + n.w +
        '" height="' + n.h + '" rx="6"/>';
      g += '<text class="nd-txt ' + (st === 'dim' ? 'st-dim' : '') + '" x="' + (n.x + n.w / 2) +
        '" y="' + (n.y + n.h / 2 + (n.sub ? -5 : 0)) + '">' + D.esc(n.label) + '</text>';
      if (n.sub) g += '<text class="nd-sub" x="' + (n.x + n.w / 2) + '" y="' +
        (n.y + n.h / 2 + 9) + '">' + D.esc(n.sub) + '</text>';
    }
    g += '</g>';
    return g;
  }

  /* ---------------- 通用：布局 + 画边 ---------------- */

  function layoutList(nodes, opt) {
    opt = opt || {};
    var w = opt.w || 54, h = opt.h || 40, gap = opt.gap || 30;
    var y = opt.y != null ? opt.y : 46;
    var x = opt.x != null ? opt.x : 16;
    var out = [], byId = {};
    for (var i = 0; i < nodes.length; i++) {
      var n = Object.assign({}, nodes[i]);
      n.w = n.kind === 'null' ? 40 : w;
      n.h = n.kind === 'null' ? 26 : h;
      n.x = x; n.y = y + (n.kind === 'null' ? (h - n.h) / 2 : 0);
      x += n.w + gap;
      out.push(n);
      byId[n.id] = n;
    }
    return { nodes: out, byId: byId, w: x - gap + 16, h: y + h + 16 };
  }

  function drawEdges(edges, byId, opt) {
    opt = opt || {};
    var svg = '', lane = 0;
    for (var i = 0; i < edges.length; i++) {
      var e = edges[i];
      var s = byId[e.from], t = byId[e.to];
      if (!s || !t) continue;
      var cls = e.kind === 'next' ? 'next' : e.kind === 'prior' ? 'prior' :
        e.kind === 'lchild' ? 'lchild' : e.kind === 'rchild' ? 'rchild' :
          e.kind === 'thread' ? 'thread' : e.kind === 'graph' ? 'graph' :
            e.kind === 'link' ? 'link' : e.kind === 'cur' ? 'next' : 'next';
      if (e.kind === 'link') {
        svg += '<line class="ed e-dim" x1="' + (s.x + s.w) + '" y1="' + (s.y + s.h / 2) +
          '" x2="' + t.x + '" y2="' + (t.y + t.h / 2) + '"/>';
        continue;
      }
      if (opt.vertical) {
        // 垂直结构：栈/树
        var x1 = s.x + s.w / 2, y1 = s.y + s.h, x2 = t.x + t.w / 2, y2 = t.y;
        if (y2 > y1) { y1 = s.y; y2 = t.y + t.h; }
        svg += edPath(cls, 'M' + x1 + ' ' + y1 + ' C' + x1 + ' ' + (y1 + (y2 - y1) * 0.45) +
          ',' + x2 + ' ' + (y2 - (y2 - y1) * 0.45) + ',' + x2 + ' ' + y2);
        continue;
      }
      if (t.x >= s.x + s.w) {
        var ax1 = s.x + s.w, ay1 = s.y + s.h / 2;
        var ax2 = t.x, ay2 = t.y + t.h / 2;
        var dx = Math.max(22, (ax2 - ax1) * 0.55);
        svg += edPath(cls, 'M' + ax1 + ' ' + ay1 + ' C' + (ax1 + dx) + ' ' + ay1 + ',' +
          (ax2 - dx) + ' ' + ay2 + ',' + ax2 + ' ' + ay2);
      } else {
        // 回指（循环链表 / 双向链表 prior）
        var sx = s.x + s.w * 0.72, sy = s.y + s.h;
        var tx = t.x + t.w * 0.28, ty = t.y + t.h;
        var ly = Math.max(sy, ty) + 26 + lane * 13;
        lane++;
        svg += edPath(cls, 'M' + sx + ' ' + sy + ' C' + sx + ' ' + ly + ',' + tx + ' ' +
          ly + ',' + tx + ' ' + (ty + 3));
      }
    }
    return svg;
  }

  function drawMarks(marks, byId, opt) {
    var svg = '';
    for (var i = 0; i < marks.length; i++) {
      var m = marks[i], n = byId[m.id];
      if (!n) continue;
      var side = m.side || 'top';
      var txt = D.esc(m.text);
      var cls = 'mk-text' + (m.index ? ' mk-idx' : '');
      if (side === 'top') {
        var cx = n.x + n.w / 2, top = n.y - 4;
        var ty2 = top - 6 - (m.lane || 0) * 0;
        svg += '<text class="' + cls + '" x="' + cx + '" y="' + (ty2 - 4) + '">' + txt + '</text>';
        svg += '<line class="mk-line" x1="' + cx + '" y1="' + (ty2 + 1) + '" x2="' + cx +
          '" y2="' + top + '" marker-end="url(#ah-hot)"/>';
      } else if (side === 'bottom') {
        var cx2 = n.x + n.w / 2, bot = n.y + n.h + 4;
        svg += '<line class="mk-line" x1="' + cx2 + '" y1="' + bot + '" x2="' + cx2 +
          '" y2="' + (bot + 12) + '" marker-end="url(#ah-hot)"/>';
        svg += '<text class="' + cls + '" x="' + cx2 + '" y="' + (bot + 24) + '">' + txt + '</text>';
      } else if (side === 'left') {
        var lyy = n.y + n.h / 2;
        svg += '<text class="' + cls + '" x="' + (n.x - 34) + '" y="' + (lyy - 4) + '">' + txt + '</text>';
        svg += '<line class="mk-line" x1="' + (n.x - 30) + '" y1="' + lyy + '" x2="' +
          (n.x - 2) + '" y2="' + lyy + '" marker-end="url(#ah-hot)"/>';
      } else {
        var ryy = n.y + n.h / 2;
        svg += '<line class="mk-line" x1="' + (n.x + n.w + 2) + '" y1="' + ryy + '" x2="' +
          (n.x + n.w + 26) + '" y2="' + ryy + '" marker-end="url(#ah-hot)"/>';
        svg += '<text class="' + cls + '" x="' + (n.x + n.w + 30) + '" y="' + (ryy - 4) + '">' + txt + '</text>';
      }
    }
    return svg;
  }

  /* ---------------- 各 kind ---------------- */

  function rList(L) {
    var cnt = (L.nodes || []).length;
    var compact = L.compact || cnt > 6;
    var nw = compact ? 38 : 54, ng = compact ? 7 : 30;
    var lay = layoutList(L.nodes, { w: nw, h: compact ? 34 : 40, gap: ng, y: compact ? 44 : 52 });
    var pad = compact ? 26 : 34;
    var svg = '<svg class="lv-svg" width="' + (lay.w + pad) + '" height="' + (lay.h + 20) +
      '" viewBox="-' + pad / 2 + ' 0 ' + (lay.w + pad) + ' ' + (lay.h + 20) + '">' + defs();
    svg += drawEdges(L.edges || [], lay.byId);
    svg += drawMarks(L.marks || [], lay.byId);
    for (var i = 0; i < lay.nodes.length; i++) svg += nodeGroup(lay.nodes[i]);
    svg += '</svg>';
    return svg;
  }

  function rVlist(L) {
    // 自底向上：数组下标 0 在底部
    var w = 62, h = 34, gap = 12, x = 70;
    var n = L.nodes.length;
    var order = L.nodes;
    var byId = {}, nodes = [];
    var baseY = 26 + n * (h + gap);
    for (var i = 0; i < n; i++) {
      var nd = Object.assign({}, order[i]);
      nd.w = w; nd.h = h;
      nd.x = x;
      nd.y = baseY - (i + 1) * (h + gap) + gap;
      byId[nd.id] = nd;
      nodes.push(nd);
    }
    var H = baseY + 20;
    var svg = '<svg class="lv-svg" width="' + (x + w + 90) + '" height="' + H + '" viewBox="0 0 ' +
      (x + w + 90) + ' ' + H + '">' + defs();
    svg += drawEdges((L.edges || []).map(function (e) { return e; }), byId, { vertical: true });
    svg += drawMarks(L.marks || [], byId);
    for (var k = 0; k < nodes.length; k++) svg += nodeGroup(nodes[k]);
    svg += '</svg>';
    return svg;
  }

  function rTree(L) {
    var W = 50, H = 34, XG = 26, YG = 66;
    var byId = {}, children = {}, order = [];
    (L.nodes || []).forEach(function (n) { byId[n.id] = Object.assign({}, n); });
    (L.edges || []).forEach(function (e) {
      if (e.kind === 'lchild' || e.kind === 'rchild') {
        (children[e.from] = children[e.from] || []).push(e.to);
      }
    });
    var rootId = L.root || (L.nodes[0] && L.nodes[0].id);

    // 1) 中序定位 x
    var xi = 0, depthOf = {};
    function walk(id, d) {
      var f = children[id] || [];
      var lc = null, rc = null;
      for (var i = 0; i < f.length; i++) {
        if ((L.edges || []).some(function (e) { return e.from === id && e.to === f[i] && e.kind === 'lchild'; })) lc = f[i];
        else rc = f[i];
      }
      if (lc) walk(lc, d + 1);
      var nd = byId[id];
      nd.order = xi++;
      nd.depth = d;
      depthOf[id] = d;
      if (rc) walk(rc, d + 1);
    }
    if (rootId && byId[rootId]) walk(rootId, 0);
    // 未被访问到的结点（如线索指向的孤立结点）追加到末尾
    (L.nodes || []).forEach(function (n) {
      if (byId[n.id].order == null) { byId[n.id].order = xi++; byId[n.id].depth = 0; }
    });

    var nodes = [], maxDepth = 0;
    (L.nodes || []).forEach(function (n) {
      var nd = byId[n.id];
      nd.w = W; nd.h = H;
      nd.x = 20 + nd.order * (W + XG);
      nd.y = 30 + nd.depth * YG;
      maxDepth = Math.max(maxDepth, nd.depth);
      nodes.push(nd);
    });

    var totalW = 40 + xi * (W + XG);
    var totalH = 30 + (maxDepth + 1) * YG + 10;
    var svg = '<svg class="lv-svg" width="' + totalW + '" height="' + totalH + '" viewBox="0 0 ' +
      totalW + ' ' + totalH + '">' + defs();

    (L.edges || []).forEach(function (e) {
      var s = byId[e.from], t = byId[e.to];
      if (!s || !t) return;
      if (e.kind === 'thread') {
        svg += edPath('thread', 'M' + (s.x + s.w) + ' ' + (s.y + s.h * 0.6) + ' C' +
          (s.x + s.w + 30) + ' ' + (s.y + 30) + ',' + (t.x - 30) + ' ' + (t.y + t.h - 6) + ',' +
          t.x + ' ' + (t.y + t.h * 0.4));
        return;
      }
      var l = e.kind === 'lchild';
      var x1 = s.x + s.w * (l ? 0.33 : 0.67), y1 = s.y + s.h;
      var x2 = t.x + t.w / 2, y2 = t.y;
      var my = y1 + (y2 - y1) * 0.5;
      svg += edPath(l ? 'lchild' : 'rchild', 'M' + x1 + ' ' + y1 + ' C' + x1 + ' ' + my + ',' +
        x2 + ' ' + my + ',' + x2 + ' ' + y2);
    });

    svg += drawMarks(L.marks || [], byId);
    for (var i = 0; i < nodes.length; i++) svg += nodeGroup(nodes[i]);
    svg += '</svg>';
    return svg;
  }

  function rGraph(L) {
    var n = (L.nodes || []).length;
    if (!n) return '<div class="lv-caption">（空图）</div>';
    var R = Math.max(78, n * 26), r = 21;
    var cx = R + 40, cy = R + 30;
    var byId = {}, nodes = [];
    for (var i = 0; i < n; i++) {
      var nd = Object.assign({}, L.nodes[i]);
      var ang = -Math.PI / 2 + i * 2 * Math.PI / n;
      nd.kind = 'circle';
      nd.w = nd.h = r * 2;
      nd.cx = cx + R * Math.cos(ang);
      nd.cy = cy + R * Math.sin(ang);
      nd.x = nd.cx - r; nd.y = nd.cy - r;
      byId[nd.id] = nd;
      nodes.push(nd);
    }
    var W = 2 * (R + 40), H = 2 * (R + 32);
    var svg = '<svg class="lv-svg" width="' + W + '" height="' + H + '" viewBox="0 0 ' + W + ' ' + H + '">' + defs();

    (L.edges || []).forEach(function (e) {
      var s = byId[e.from], t = byId[e.to];
      if (!s || !t || s === t) return;
      var dx = t.cx - s.cx, dy = t.cy - s.cy, len = Math.sqrt(dx * dx + dy * dy) || 1;
      var ux = dx / len, uy = dy / len;
      var x1 = s.cx + ux * r, y1 = s.cy + uy * r;
      var x2 = t.cx - ux * (r + 2), y2 = t.cy - uy * (r + 2);
      var cls = e.kind === 'graph' ? 'graph' : (e.state === 'active' ? 'next' : 'graph');
      svg += (e.directed === false)
        ? '<line class="ed e-' + cls + '" x1="' + x1 + '" y1="' + y1 + '" x2="' + x2 + '" y2="' + y2 + '"/>'
        : edPath(cls, 'M' + x1 + ' ' + y1 + ' L' + x2 + ' ' + y2);
      if (e.label) {
        svg += '<text class="lb-ptr" x="' + ((x1 + x2) / 2) + '" y="' + ((y1 + y2) / 2 - 5) +
          '" text-anchor="middle">' + D.esc(e.label) + '</text>';
      }
    });
    for (var k = 0; k < nodes.length; k++) svg += nodeGroup(nodes[k]);
    svg += '</svg>';
    return svg;
  }

  function rGrid(L) {
    var cols = L.cols || (L.cells && L.cells.length) || 1;
    var cells = L.cells || [];
    var rows = Math.ceil(cells.length / cols);
    var h = '<table class="lv-grid"><thead><tr><th></th>';
    var c = 0;
    for (; c < cols; c++) h += '<th>' + (L.colLabels ? D.esc(L.colLabels[c]) : c) + '</th>';
    h += '</tr></thead><tbody>';
    for (var r = 0; r < rows; r++) {
      h += '<tr><th class="rowlab">' + (L.rowLabels ? D.esc(L.rowLabels[r]) : r) + '</th>';
      for (var cc = 0; cc < cols; cc++) {
        var it = cells[r * cols + cc];
        if (!it) { h += '<td class="empty"></td>'; continue; }
        var st = it.state && it.state !== 'normal' ? ' ' + it.state : '';
        h += '<td class="' + (it.v === '' || it.v == null ? 'empty' : '') + st + '">' +
          (it.v === '' || it.v == null ? '' : D.esc(it.v)) +
          (it.sub != null ? '<span class="cell-idx">' + D.esc(it.sub) + '</span>' : '') + '</td>';
      }
      h += '</tr>';
    }
    h += '</tbody></table>';
    return h;
  }

  function rAdj(L) {
    var w = 56, h = 32, rowH = 52, ew = 62, eh = 28, x0 = 14, ey0 = 8, egap = 24;
    var rows = L.adj || [];
    var byId = {};
    var nodes = [];
    var maxChain = 0;
    rows.forEach(function (r, i) {
      var y = 22 + i * rowH;
      var v = { id: r.id, label: r.label, state: r.state || 'normal', sub: r.sub, w: w, h: h, x: x0, y: y };
      byId[r.id] = v; nodes.push(v);
      var chain = r.chain || [];
      maxChain = Math.max(maxChain, chain.length);
      chain.forEach(function (cn, k) {
        var nd = {
          id: cn.id, label: String(cn.adj), sub: '', state: cn.state || 'normal',
          w: ew, h: eh, x: x0 + w + 30 + k * (ew + egap), y: y + (h - eh) / 2
        };
        byId[cn.id] = nd; nodes.push(nd);
        var e = {
          from: k === 0 ? r.id : chain[k - 1].id, to: cn.id,
          kind: k === 0 ? 'next' : 'next'
        };
        (L._edges = L._edges || []).push(e);
      });
    });
    var edges = L._edges || [];
    var totalW = x0 + w + 30 + Math.max(1, maxChain) * (ew + egap) + 20;
    var totalH = 22 + rows.length * rowH + 10;
    var svg = '<svg class="lv-svg" width="' + totalW + '" height="' + totalH + '" viewBox="0 0 ' +
      totalW + ' ' + totalH + '">' + defs();
    svg += drawEdges(edges, byId);
    // 顶点表 / 边结点链 的分隔提示
    svg += '<text class="lb" x="' + (x0 + w / 2) + '" y="12" text-anchor="middle">顶点表</text>';
    svg += '<text class="lb" x="' + (x0 + w + 30 + 20) + '" y="12">边结点链</text>';
    for (var i = 0; i < nodes.length; i++) svg += nodeGroup(nodes[i]);
    svg += '</svg>';
    return svg;
  }

  /* ---------------- 入口 ---------------- */

  var LogicView = {
    el: null,
    init: function (el) { this.el = el; },

    render: function (snap) {
      var L = snap && snap.logic;
      var cap = (L && L.caption) || snap.caption || '';
      var head = cap ? '<div class="lv-caption">' + cap + '</div>' : '';
      if (!L || L.kind === 'none') {
        this.el.innerHTML = head + '<div class="empty-hint">本结构没有独立的结点视图</div>';
        return;
      }
      var body = '';
      switch (L.kind) {
        case 'vlist': body = rVlist(L); break;
        case 'tree': body = rTree(L); break;
        case 'graph': body = rGraph(L); break;
        case 'grid': body = rGrid(L); break;
        case 'adjlist': L._edges = []; body = rAdj(L); break;
        default: body = rList(L);
      }
      this.el.innerHTML = head + body;
    },

    /** 与存储视图联动：高亮同一个 id 的结点 */
    highlight: function (id) {
      if (!this.el) return;
      var on = this.el.querySelectorAll('.lv-on');
      for (var i = 0; i < on.length; i++) on[i].classList.remove('lv-on');
      if (!id) return;
      var g = this.el.querySelector('[data-id="' + id + '"]');
      if (g) {
        g.classList.add('lv-on');
        var box = g.querySelector('.nd-box');
        if (box) box.style.filter = 'drop-shadow(0 0 6px #ffcf4d)';
      }
    }
  };

  D.LogicView = LogicView;

})();
