/* ============================================================
 * core.js —— 数据模型与工具层
 *
 * 设计要点（三层解耦）：
 *   ① 结构模块(structures) 产出「步骤快照」数组 steps
 *   ② 播放器(player) 只负责在快照之间移动
 *   ③ 三个渲染器(views) 都是纯函数：snapshot -> DOM/SVG
 *
 * 一份快照同时描述：
 *   vars   —— 栈区里的变量（指针/下标）
 *   blocks —— 数据区/堆区的内存块（每块有真实起始地址）
 *   logic  —— 逻辑结构（结点 + 边）
 * 因此「逻辑视图」与「存储视图」天然同步，不存在两套状态。
 * ============================================================ */
(function () {
  'use strict';

  var D = window.DSViz = window.DSViz || {};
  D.modules = [];
  D.register = function (m) { D.modules.push(m); return m; };

  /* ---------------- 基础工具 ---------------- */

  D.hex = function (n, w) {
    w = w || 4;
    var s = (n >>> 0).toString(16).toUpperCase();
    while (s.length < w) s = '0' + s;
    return '0x' + s;
  };

  D.deep = function (o) { return JSON.parse(JSON.stringify(o)); };

  /** 确定性伪随机（保证每次演示的地址分布一致，便于课堂上重复讲解） */
  D.rnd = function (seed) {
    var s = (seed >>> 0) || 12345;
    return function () {
      s = (Math.imul(s, 1664525) + 1013904223) >>> 0;
      return s / 4294967296;
    };
  };

  /**
   * 地址池：模拟 malloc 返回的「不连续」内存。
   * 顺序被打乱，因此相邻申请的结点地址并不相邻 —— 这正是链式存储
   * 与顺序存储最本质的差别，是课堂上的核心教学点。
   */
  D.pool = function (opt) {
    opt = opt || {};
    var align = opt.align || 8;
    var count = opt.count || 26;
    var start = opt.start || 0x0F80;
    var rand = D.rnd(opt.seed || 7);

    var arr = [];
    for (var i = 0; i < count; i++) arr.push(start + i * align);
    for (var k = arr.length - 1; k > 0; k--) {
      var j = Math.floor(rand() * (k + 1));
      var t = arr[k]; arr[k] = arr[j]; arr[j] = t;
    }
    var idx = 0;
    return {
      alloc: function () {
        if (idx < arr.length) return arr[idx++];
        return start + 0x800 + (idx++) * align;
      },
      /** 释放后插入到游标处：下一次申请会立刻复用这块空间 */
      release: function (addr) { arr.splice(idx, 0, addr); },
      peek: function () { return arr.slice(idx); }
    };
  };

  /** 一段连续内存（顺序存储 / 数组），自动按 elemSize 递增分配地址 */
  D.seg = function (base, n, elemSize, step) {
    elemSize = elemSize || 4; step = step || 1;
    var out = [];
    for (var i = 0; i < n; i++) out.push(base + i * step * elemSize);
    return out;
  };

  /* ---------------- 单元格 / 内存块 ---------------- */

  D.cell = function (k, v, opt) {
    var c = { k: k, v: v, ref: null, state: 'normal' };
    if (opt) for (var p in opt) if (opt.hasOwnProperty(p)) c[p] = opt[p];
    return c;
  };

  D.blk = function (id, addr, cells, opt) {
    var b = { id: id, addr: addr, cells: cells, state: 'normal', role: 'node', tag: '' };
    if (opt) for (var p in opt) if (opt.hasOwnProperty(p)) b[p] = opt[p];
    b.size = b.cells.length * 4;
    return b;
  };

  /* ---------------- 代码行定位 ---------------- */

  /**
   * D.code(src) -> { lines:[...], L(sig...) }
   * 用「代码片段」查行号，避免手写行号在改动代码后错位。
   */
  D.code = function (src) {
    var lines = src.replace(/^\n+/, '').replace(/[ \t]+$/, '').split('\n');
    return {
      lines: lines,
      L: function () {
        var out = [];
        for (var a = 0; a < arguments.length; a++) {
          var sig = arguments[a], idx = -1;
          for (var i = 0; i < lines.length; i++) {
            if (lines[i].indexOf(sig) >= 0) { idx = i; break; }
          }
          if (idx < 0) throw new Error('代码行未找到: "' + sig + '"');
          out.push(idx + 1);
        }
        return out.length === 1 ? out[0] : out;
      }
    };
  };

  /* ---------------- 快照 ---------------- */

  D.snap = function (o) {
    var s = {
      lines: [], note: '', vars: [], blocks: [], stats: [], marks: [],
      logic: null, caption: '', focus: null
    };
    if (o) for (var p in o) if (o.hasOwnProperty(p)) s[p] = o[p];
    if (typeof s.lines === 'number') s.lines = [s.lines];
    if (!s.logic) s.logic = { kind: 'none' };
    return s;
  };

  /** 变量（栈区）：指针变量 / 下标变量 */
  D.v = function (name, value, opt) {
    var o = { name: name, type: '', value: value, addr: '', ref: null, state: 'normal' };
    if (opt) for (var p in opt) if (opt.hasOwnProperty(p)) o[p] = opt[p];
    return o;
  };

  /** 统计项 */
  D.stat = function (k, v) { return { k: k, v: v }; };

  /* ---------------- 从 blocks 反推逻辑结构（单链表类） ---------------- */

  D.chainLogic = function (order, blocks, opt) {
    opt = opt || {};
    var byId = {};
    for (var i = 0; i < blocks.length; i++) byId[blocks[i].id] = blocks[i];

    var nodes = [], edges = [];
    for (var n = 0; n < order.length; n++) {
      var id = order[n], b = byId[id];
      if (!b) continue;
      nodes.push({
        id: id,
        label: opt.label ? opt.label(b) : (b.tag || ''),
        sub: opt.sub ? opt.sub(b) : '',
        state: b.state === 'normal' ? (opt.state || 'normal') : b.state
      });
    }
    for (var m = 0; m < blocks.length; m++) {
      var bb = blocks[m];
      for (var c = 0; c < bb.cells.length; c++) {
        var cl = bb.cells[c];
        if (cl.ref && byId[cl.ref]) {
          edges.push({
            from: bb.id, to: cl.ref,
            kind: cl.k,
            state: cl.state === 'normal' ? 'normal' : cl.state
          });
        }
      }
    }
    return {
      kind: opt.kind || 'list',
      nodes: nodes,
      edges: edges,
      marks: opt.marks || [],
      caption: opt.caption || ''
    };
  };

  /* ---------------- 操作面板参数 ---------------- */

  D.param = function (name, label, value, opt) {
    var o = { name: name, label: label, value: value, type: 'text' };
    if (opt) for (var p in opt) if (opt.hasOwnProperty(p)) o[p] = opt[p];
    return o;
  };

  /* ---------------- 小工具 ---------------- */

  D.range = function (n) { var a = []; for (var i = 0; i < n; i++) a.push(i); return a; };

  D.esc = function (s) {
    return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  };

})();
