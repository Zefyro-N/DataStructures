/* ============================================================
 * modules/linear.js —— 第 2 章 线性表
 *   ① 顺序表 SqList      顺序存储：地址连续，插入删除要移动元素
 *   ② 单链表  LinkList   链式存储：地址离散，改指针即可增删
 *   ③ 循环链表           尾结点回指头结点，成环
 *   ④ 双向链表           每个结点两个指针域，双向可达
 *   ⑤ 静态链表           用数组下标（游标）代替指针
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  /* =========================================================
   * ① 顺序表
   * ========================================================= */
  var SEQ_MAX = 8;          // 演示用，教材中为 MAXSIZE 100
  var SEQ_BASE = 0x1000;

  var SEQ_CODE = [
    '#define MAXSIZE 8            // 演示用；教材中为 100',
    'typedef struct {',
    '    ElemType elem[MAXSIZE];   // 一整块连续空间',
    '    int      length;          // 当前表长',
    '} SqList;',
    '',
    '// 在第 i 个位置插入 e（1 ≤ i ≤ n+1）',
    'Status ListInsert(SqList &L, int i, ElemType e) {',
    '    if (i < 1 || i > L.length + 1) return ERROR;  // i 非法',
    '    if (L.length >= MAXSIZE) return OVERFLOW;     // 表已满',
    '    for (int j = L.length - 1; j >= i - 1; j--)',
    '        L.elem[j + 1] = L.elem[j];      // 元素后移一格',
    '    L.elem[i - 1] = e;                            // 空位填入 e',
    '    L.length++;                                   // 表长加 1',
    '    return OK;',
    '}',
    '',
    '// 删除第 i 个元素，用 e 返回它的值',
    'Status ListDelete(SqList &L, int i, ElemType &e) {',
    '    if (i < 1 || i > L.length) return ERROR;      // i 非法',
    '    e = L.elem[i - 1];                 // 先保存被删元素',
    '    for (int j = i; j <= L.length - 1; j++)',
    '        L.elem[j - 1] = L.elem[j];      // 元素前移一格',
    '    L.length--;                                   // 表长减 1',
    '    return OK;',
    '}'
  ].join('\n');
  var SQ = D.code(SEQ_CODE);

  function seqInit(vals) {
    var a = new Array(SEQ_MAX);
    for (var i = 0; i < SEQ_MAX; i++) a[i] = i < vals.length ? vals[i] : null;
    return a;
  }

  /** 生成顺序表的存储视图 + 逻辑视图 */
  function seqScene(arr, len, states, opt) {
    opt = opt || {};
    states = states || {};
    var cells = [], k;
    for (k = 0; k < SEQ_MAX; k++) {
      var v = arr[k];
      cells.push(D.cell('elem', v == null ? '·' : String(v), {
        id: 'c' + k,
        addr: SEQ_BASE + k * 4,
        state: states[k] || (v == null ? 'empty' : 'normal')
      }));
    }
    cells.push(D.cell('length', String(len), {
      id: 'len', addr: SEQ_BASE + SEQ_MAX * 4,
      state: opt.lenState || 'normal', flag: 'len'
    }));

    var blocks = [D.blk('sq', SEQ_BASE, cells, {
      role: 'arr', cols: SEQ_MAX + 1, perCellAddr: true,
      tag: 'SqList（' + SEQ_MAX + '×4 + 4 = ' + (SEQ_MAX * 4 + 4) + ' 字节，整块连续）'
    })];

    var nodes = [], edges = [];
    for (k = 0; k < len; k++) {
      nodes.push({
        id: 'c' + k, label: arr[k] == null ? '·' : String(arr[k]),
        sub: String(k + 1), state: states[k] || 'normal'
      });
      if (k > 0) edges.push({ from: 'c' + (k - 1), to: 'c' + k, kind: 'link' });
    }
    var marks = [];
    if (opt.i != null && opt.i >= 1 && opt.i <= len + 1)
      marks.push({ id: 'c' + Math.min(opt.i - 1, len - 1), text: 'i=' + opt.i, side: 'top', index: true });
    if (opt.j != null && opt.j >= 0 && opt.j < len)
      marks.push({ id: 'c' + opt.j, text: 'j=' + (opt.j + 1), side: 'bottom', index: true });

    return {
      blocks: blocks,
      logic: {
        kind: 'list', nodes: nodes, edges: edges, marks: marks,
        caption: '逻辑结构：线性表 (a₁ … aₙ)，n = ' + len + '；逻辑相邻 ↔ 物理相邻'
      }
    };
  }

  function seqSteps(builder) {
    var out = [];
    return {
      out: out,
      S: function (o) {
        var sc = seqScene(o.arr, o.len, o.states, o.opt || {});
        out.push(D.snap({
          blocks: sc.blocks, logic: sc.logic,
          lines: o.lines, note: o.note,
          vars: o.vars || [],
          stats: o.stats || [
            D.stat('n', o.len), D.stat('MAXSIZE', SEQ_MAX), D.stat('移动次数', o.moves || 0)
          ]
        }));
      }
    };
  }

  var seqlist = D.register({
    id: 'seqlist', group: '线性表', title: '顺序表 SqList', tag: '顺序存储',
    desc: '顺序表用<b>一整块连续空间</b>存放所有元素：' +
      '<code>elem[i]</code> 的地址 = 基址 + i × 4，因此可以「随机存取」。' +
      '代价是插入/删除必须<b>成批移动元素</b>——移动的根源就在存储结构本身。',
    code: SEQ_CODE,
    ops: [
      {
        label: '在第 i 个位置插入 e',
        params: [D.param('i', 'i', 3, { type: 'number', min: 1, max: SEQ_MAX, width: 44 }),
          D.param('e', 'e', 'x', { width: 44 })],
        run: function (p) {
          var arr = seqInit(['a', 'b', 'c', 'd', 'e']);
          var len = 5;
          var i = parseInt(p.i, 10); if (isNaN(i)) i = 3;
          var e = String(p.e == null ? 'x' : p.e).trim() || 'x';
          var T = seqSteps(), moves = 0;

          T.S({
            arr: arr, len: len, lines: SQ.L('i > L.length + 1'),
            note: '调用 <code>ListInsert(L, ' + i + ', ' + e + ')</code>。先做合法性检查：' +
              '要求 <code>1 ≤ i ≤ n+1</code>，此处 n = 5，i = ' + i + '。',
            vars: [D.v('i', i, { type: 'int', addr: 0x7FFC10 })]
          });

          if (i < 1 || i > len + 1) {
            T.S({
              arr: arr, len: len, lines: SQ.L('i > L.length + 1'),
              note: '<b>i 非法，直接返回 ERROR</b>。注意：任何修改之前先做检查，表内数据没有被破坏。',
              vars: [D.v('i', i, { type: 'int', addr: 0x7FFC10 })]
            });
            return T.out;
          }

          T.S({
            arr: arr, len: len, lines: SQ.L('L.length >= MAXSIZE'),
            note: '检查表是否已满：<code>length = ' + len + '，MAXSIZE = ' + SEQ_MAX + '</code>，还有空位。' +
              '这一步是顺序存储特有的——<b>空间在定义时就固定了</b>。',
            vars: [D.v('i', i, { type: 'int', addr: 0x7FFC10 })]
          });

          // 元素后移
          for (var j = len - 1; j >= i - 1; j--) {
            var st = {}; st[j] = 'active'; st[j + 1] = 'new';
            T.S({
              arr: arr, len: len, states: st, moves: moves,
              lines: SQ.L('for (int j = L.length - 1', 'L.elem[j + 1] = L.elem[j]'),
              note: '第 ' + (j + 1) + ' 个元素 <code>' + arr[j] + '</code> 后移一格：' +
                '<code>L.elem[' + (j + 1) + '] = L.elem[' + j + ']</code>。' +
                '注意这是<b>赋值（拷贝）</b>，原位置还留着副本。',
              vars: [D.v('j', j, { type: 'int', addr: 0x7FFC14 }), D.v('i', i, { type: 'int', addr: 0x7FFC10 })],
              opt: { j: j, i: i }
            });
            arr[j + 1] = arr[j];
            moves++;
          }

          var st2 = {}; st2[i - 1] = 'new';
          arr[i - 1] = e;
          T.S({
            arr: arr, len: len, states: st2, moves: moves, opt: { i: i },
            lines: SQ.L('L.elem[i - 1] = e'),
            note: '空位填上新元素：<code>L.elem[' + (i - 1) + '] = ' + e + '</code>。' +
              (moves ? '前面一共搬动了 <b>' + moves + '</b> 个元素——这就是顺序存储插入的代价 O(n)。'
                : ' i = n+1，直接放在末尾，<b>不需要移动任何元素</b>。')
          });

          T.S({
            arr: arr, len: len + 1, states: (function () { var s = {}; s[SEQ_MAX] = 'new'; return s; })(),
            moves: moves, opt: { i: i }, lines: SQ.L('L.length++;'),
            note: '表长加 1：<code>L.length = ' + (len + 1) + '</code>。' +
              '元素值本身没变，变的只是「表长」这一个整数。',
            stats: [D.stat('n', len + 1), D.stat('MAXSIZE', SEQ_MAX), D.stat('移动次数', moves)]
          });

          return T.out;
        }
      },
      {
        label: '删除第 i 个元素',
        params: [D.param('i', 'i', 2, { type: 'number', min: 1, max: SEQ_MAX, width: 44 })],
        run: function (p) {
          var arr = seqInit(['a', 'b', 'c', 'd', 'e', 'f']);
          var len = 6;
          var i = parseInt(p.i, 10); if (isNaN(i)) i = 2;
          var T = seqSteps(), moves = 0;

          T.S({
            arr: arr, len: len, lines: SQ.L('i > L.length) return'),
            note: '调用 <code>ListDelete(L, ' + i + ', e)</code>，检查 <code>1 ≤ i ≤ n</code>。',
            vars: [D.v('i', i, { type: 'int', addr: 0x7FFC10 })]
          });
          if (i < 1 || i > len) {
            T.S({
              arr: arr, len: len, lines: SQ.L('i > L.length) return'),
              note: '<b>i 非法，返回 ERROR</b>。'
            });
            return T.out;
          }
          var e = arr[i - 1];
          var sk = {}; sk[i - 1] = 'active';
          T.S({
            arr: arr, len: len, states: sk, opt: { i: i },
            lines: SQ.L('e = L.elem[i - 1]'),
            note: '先保存被删元素 <code>e = L.elem[' + (i - 1) + '] = ' + e + '</code>。',
            vars: [D.v('i', i, { type: 'int', addr: 0x7FFC10 }), D.v('e', e, { type: 'ElemType', addr: 0x7FFC18 })]
          });
          for (var j = i; j <= len - 1; j++) {
            var st = {}; st[j] = 'active'; st[j - 1] = 'new';
            T.S({
              arr: arr, len: len, states: st, moves: moves, opt: { j: j - 1 },
              lines: SQ.L('for (int j = i; j <= L.length - 1', 'L.elem[j - 1] = L.elem[j]'),
              note: '第 ' + (j + 1) + ' 个元素 <code>' + arr[j] + '</code> 前移一格：' +
                '<code>L.elem[' + (j - 1) + '] = L.elem[' + j + ']</code>。',
              vars: [D.v('j', j, { type: 'int', addr: 0x7FFC14 })]
            });
            arr[j - 1] = arr[j];
            moves++;
          }
          T.S({
            arr: arr, len: len, states: (function () { var s = {}; s[len - 1] = 'dead'; return s; })(),
            moves: moves, lines: SQ.L('L.length--;'),
            note: '表长减 1。<b>注意</b>：最后一个格子里仍然残留着旧值 <code>' + arr[len - 1] +
              '</code>，程序只是不再承认它属于表——内存没有被擦除。',
            stats: [D.stat('n', len - 1), D.stat('MAXSIZE', SEQ_MAX), D.stat('移动次数', moves)]
          });
          return T.out;
        }
      }
    ]
  });

  /* =========================================================
   * ② 单链表（带头结点）
   * ========================================================= */
  var NL_CODE = [
    'typedef struct LNode {',
    '    ElemType      data;   // 数据域',
    '    struct LNode *next;   // 指针域：存放"下一个结点的地址"',
    '} LNode, *LinkList;',
    '',
    '// 在第 i 个位置之前插入元素 e（带头结点）',
    'Status ListInsert(LinkList &L, int i, ElemType e) {',
    '    LNode *p = L; int j = 0;',
    '    while (p && j < i - 1) {          // 顺链走到第 i-1 个结点',
    '        p = p->next; j++;',
    '    }',
    '    if (!p || j > i - 1) return ERROR;',
    '    LNode *s = new LNode;      // 申请空间，地址由系统定',
    '    s->data = e;',
    '    s->next = p->next;         // ① 先把 s 的后继接上',
    '    p->next = s;               // ② 再让 p 指向 s（①②不能颠倒）',
    '    return OK;',
    '}',
    '',
    '// 删除第 i 个结点，并用 e 返回其值',
    'Status ListDelete(LinkList &L, int i, ElemType &e) {',
    '    LNode *p = L; int j = 0;',
    '    while (p->next && j < i - 1) { p = p->next; ++j; }',
    '    if (!(p->next) || j > i - 1) return ERROR;',
    '    LNode *q = p->next;        // q 指向被删结点',
    '    p->next = q->next;         // 越过 q，把链重新接上',
    '    e = q->data;',
    '    delete q;                  // 释放这块空间',
    '    return OK;',
    '}'
  ].join('\n');
  var NL = D.code(NL_CODE);

  function ListPool(seed) {
    return D.pool({ align: 20, start: 0x0F80, count: 30, seed: seed || 11 });
  }

  /** 通用单链场景：head + nodes */
  function chainScene(m, opt) {
    opt = opt || {};
    var byId = {}, blocks = [];
    var stOf = m.states || {};

    m.nodes.forEach(function (n) {
      var st = stOf[n.id] || 'normal';
      var isHead = n.id === 'H';
      blocks.push(D.blk(n.id, n.addr, [
        D.cell('data', isHead ? '—' : (n.data == null ? '?' : String(n.data)), {
          state: st, flag: isHead ? 'head' : ''
        }),
        D.cell('next', n.next ? D.hex(m.addrOf(n.next)) : 'NULL', { ref: n.next, state: st })
      ], { state: st, tag: isHead ? '头结点' : '结点 ' + (n.data == null ? '?' : n.data) }));
      byId[n.id] = n;
    });

    // 逻辑顺序：从 head 顺 next 链走
    var order = [], id = m.headId || 'H', guard = 0;
    while (id && guard++ < 80 && order.indexOf(id) < 0) {
      order.push(id);
      var nd = byId[id];
      id = nd ? nd.next : null;
    }

    var nodes = order.map(function (nid) {
      return {
        id: nid,
        label: nid === 'H' ? 'head' : String(byId[nid].data == null ? '?' : byId[nid].data),
        sub: D.hex(byId[nid].addr),
        state: (m.states && m.states[nid]) || 'normal'
      };
    });
    // 边：按指针域里真实存的地址连，而不是按显示顺序硬连
    var edges = [];
    order.forEach(function (nid) {
      var nd = byId[nid];
      if (!nd) return;
      if (nd.next && byId[nd.next]) edges.push({ from: nid, to: nd.next, kind: 'next' });
    });
    // 链尾指向 NULL 时，显式画一个 NULL 端子
    var lastId = order[order.length - 1];
    if (lastId && byId[lastId] && !byId[lastId].next) {
      nodes.push({ id: '__null', label: 'NULL', kind: 'null' });
      edges.push({ from: lastId, to: '__null', kind: 'next' });
    }
    // 尚未挂上链的结点（刚 new 出来 / 刚被摘下来）单独浮在右侧
    m.nodes.forEach(function (n) {
      if (order.indexOf(n.id) >= 0) return;
      var stx = (m.states && m.states[n.id]) || 'dim';
      nodes.push({
        id: n.id,
        label: String(n.data == null ? '?' : n.data),
        sub: D.hex(n.addr),
        state: stx === 'normal' ? 'dim' : stx
      });
    });
    var marks = [];
    (m.ptrs || []).forEach(function (p) {
      marks.push({ id: p.node, text: p.name, side: p.side || 'top', index: p.index });
    });

    return {
      blocks: blocks,
      logic: {
        kind: 'list', nodes: nodes, edges: edges, marks: marks,
        caption: opt.caption || '逻辑结构：链表（逻辑相邻，物理不必相邻）'
      }
    };
  }

  function newListState() {
    var pool = ListPool(11);
    var seq = 0;
    var nodes = [];
    var byId = {};
    var list = {
      nodes: nodes,
      headId: 'H',
      states: {},
      ptrs: [],
      addrOf: function (id) { var n = byId[id]; return n ? n.addr : 0; },
      mk: function (id, data) {
        var n = { id: id, addr: pool.alloc(), data: data == null ? null : data, next: null };
        nodes.push(n); byId[id] = n;
        return n;
      },
      get: function (id) { return byId[id]; },
      free: function (id) { if (byId[id]) pool.release(byId[id].addr); },
      pool: pool,
      nextId: function (pre) { seq++; return pre + seq; }
    };
    list.mk('H', null);
    return list;
  }

  function chainSteps(L, body) {
    var out = [];
    return {
      out: out,
      S: function (o) {
        if (o.states) { for (var k in o.states) L.states[k] = o.states[k]; }
        var sc = chainScene(L, { caption: o.caption });
        out.push(D.snap({
          blocks: sc.blocks, logic: sc.logic,
          lines: o.lines, note: o.note,
          vars: o.vars || [], stats: o.stats || []
        }));
      },
      clearStates: function () { L.states = {}; },
      setPtrs: function (arr) { L.ptrs = arr || []; }
    };
  }

  var singly = D.register({
    id: 'singly', group: '线性表', title: '单链表 LinkList', tag: '链式存储',
    desc: '链表的每个结点由 <b>malloc 单独申请</b>，块与块之间夹着空闲区，' +
      '所以「逻辑上相邻」的两个结点在内存里<b>可能离得很远</b>。' +
      '真正把它们串起来的是指针域里存的<b>地址值</b>——图中的箭头只是这个地址的可视化。',
    code: NL_CODE,
    ops: [
      {
        label: '建表：尾插 a b c d',
        run: function () {
          var L = newListState();
          var T = chainSteps(L);
          var tail = 'H';
          var items = ['a', 'b', 'c', 'd'];
          T.setPtrs([{ name: 'L', node: 'H', side: 'top' }]);
          T.S({
            lines: NL.L('LNode *p = L; int j = 0;'),
            note: '先建一个<b>头结点</b>：它的数据域不用，只用来统一空表和非空表的操作。' +
              '它的地址 <code>' + D.hex(L.get('H').addr) + '</code> 就是链表的名字 <code>L</code>。',
            vars: [D.v('L', D.hex(L.get('H').addr), { type: 'LinkList', ref: 'H', addr: 0x7FFC00, state: 'active' })],
            stats: [D.stat('结点数', 1), D.stat('逻辑长度', 0)]
          });

          items.forEach(function (ch, idx) {
            T.clearStates();
            var id = L.nextId('S');
            var n = L.mk(id, null);
            L.get(tail).next = id;
            T.setPtrs([{ name: 'L', node: 'H' }, { name: 's', node: id, side: 'top' }]);
            T.S({
              states: (function () { var s = {}; s[id] = 'new'; s[tail] = 'active'; return s; })(),
              lines: NL.L('LNode *s = new LNode;'),
              note: '第 ' + (idx + 1) + ' 次 <code>new LNode</code>：系统给的地址是 <code>' +
                D.hex(n.addr) + '</code>。' + (idx > 0 ?
                  '与上一个结点 <code>' + D.hex(L.addrOf(tail)) + '</code> 相差 ' +
                  (n.addr - L.addrOf(tail)) + ' 字节——<b>并不连续</b>。' : ''),
              vars: [D.v('L', D.hex(L.get('H').addr), { type: 'LinkList', ref: 'H', addr: 0x7FFC00 }),
                D.v('s', D.hex(n.addr), { type: 'LNode *', ref: id, addr: 0x7FFC04, state: 'active' })],
              stats: [D.stat('结点数', L.nodes.length), D.stat('逻辑长度', idx)]
            });

            n.data = ch;
            T.clearStates();
            T.S({
              states: (function () { var s = {}; s[id] = 'new'; return s; })(),
              lines: NL.L('s->data = e;'),
              note: '把数据写进新结点：<code>s->data = ' + ch + '</code>。此时 <code>s->next</code> 还是个随机值。',
              vars: [D.v('L', D.hex(L.get('H').addr), { type: 'LinkList', ref: 'H', addr: 0x7FFC00 }),
                D.v('s', D.hex(n.addr), { type: 'LNode *', ref: id, addr: 0x7FFC04 })],
              stats: [D.stat('结点数', L.nodes.length), D.stat('逻辑长度', idx + 1)]
            });

            T.clearStates();
            T.S({
              states: (function () { var s = {}; s[id] = 'active'; s[tail] = 'active'; return s; })(),
              lines: NL.L('s->next = p->next;'),
              note: '尾插：<code>' + (tail === 'H' ? 'head' : 'p') + '->next = s</code>，' +
                '指针域里存下了地址 <code>' + D.hex(n.addr) + '</code>。链长了一节。',
              vars: [D.v('L', D.hex(L.get('H').addr), { type: 'LinkList', ref: 'H', addr: 0x7FFC00 })],
              stats: [D.stat('结点数', L.nodes.length), D.stat('逻辑长度', idx + 1)]
            });
            tail = id;
          });

          T.clearStates();
          T.setPtrs([{ name: 'L', node: 'H', side: 'top' }]);
          var addrOrder = L.nodes.slice().map(function (n) { return n.data; });
          T.S({
            lines: [],
            note: '建表完成。请看两栏的差别：<b>逻辑视图</b>上是整齐的 ' +
              items.join('→') + '；<b>存储视图</b>里四块地址分别是 ' +
              L.nodes.slice(1).map(function (n) { return D.hex(n.addr); }).join(' / ') +
              '，中间还夹着空闲空间。' +
              '<b>顺序 ≠ 地址顺序</b>，这正是链式存储的本质。',
            vars: [D.v('L', D.hex(L.get('H').addr), { type: 'LinkList', ref: 'H', addr: 0x7FFC00 })],
            stats: [D.stat('结点数', L.nodes.length), D.stat('逻辑长度', items.length),
            D.stat('空间', 'O(n)')]
          });
          return T.out;
        }
      },
      {
        label: '在第 i 个位置前插入 e',
        params: [D.param('i', 'i', 3, { type: 'number', min: 1, max: 6, width: 44 }),
          D.param('e', 'e', 'x', { width: 44 })],
        run: function (p) {
          var L = newListState();
          var T = chainSteps(L);
          ['a', 'b', 'c', 'd'].forEach(function (ch) {
            var id = L.nextId('N');
            L.mk(id, ch);
            var last = L.nodes[L.nodes.length - 2];
            last.next = id;
          });
          var i = parseInt(p.i, 10); if (isNaN(i)) i = 3;
          var e = String(p.e == null ? 'x' : p.e).trim() || 'x';
          var len = 4;

          T.clearStates();
          T.setPtrs([{ name: 'L', node: 'H' }, { name: 'p', node: 'H', side: 'bottom' }]);
          T.S({
            lines: NL.L('LNode *p = L; int j = 0;'),
            note: '插入第 ' + i + ' 个位置：要让 <code>p</code> 走到<b>第 i-1 个结点</b>（头结点算第 0 个）。',
            vars: [D.v('p', D.hex(L.get('H').addr), { type: 'LNode *', ref: 'H', addr: 0x7FFC04, state: 'active' }),
              D.v('j', 0, { type: 'int', addr: 0x7FFC08 })],
            stats: [D.stat('逻辑长度', len), D.stat('比较次数', 0)]
          });

          if (i < 1 || i > len + 1) {
            T.S({
              lines: NL.L('if (!p || j > i - 1)'),
              note: '<b>i 超出范围 [1, ' + (len + 1) + ']，返回 ERROR。</b>链式存储插入的合法位置由链长决定。',
              vars: [D.v('p', D.hex(L.get('H').addr), { type: 'LNode *', ref: 'H', addr: 0x7FFC04 }),
                D.v('j', 0, { type: 'int', addr: 0x7FFC08 })]
            });
            return T.out;
          }

          var pid = 'H', j = 0, cmps = 0;
          while (j < i - 1) {
            pid = L.get(pid).next; j++; cmps++;
            T.clearStates();
            T.setPtrs([{ name: 'L', node: 'H' }, { name: 'p', node: pid, side: 'bottom' }]);
            T.S({
              states: (function () { var s = {}; s[pid] = 'active'; return s; })(),
              lines: NL.L('while (p && j < i - 1)'),
              note: '顺链走一步：<code>p = p->next</code>，现在 p 指向地址 <code>' +
                D.hex(L.get(pid).addr) + '</code> 的结点，j = ' + j + '。' +
                '注意 walk 的成本：<b>不能像顺序表那样直接算地址</b>。',
              vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04, state: 'active' }),
                D.v('j', j, { type: 'int', addr: 0x7FFC08 })],
              stats: [D.stat('逻辑长度', len), D.stat('比较次数', cmps)]
            });
          }

          var sid = L.nextId('N');
          var sn = L.mk(sid, null);
          T.setPtrs([{ name: 'p', node: pid, side: 'bottom' }, { name: 's', node: sid, side: 'top' }]);
          T.S({
            states: (function () { var s = {}; s[sid] = 'new'; s[pid] = 'active'; return s; })(),
            lines: NL.L('LNode *s = new LNode;'),
            note: '申请新结点：地址 <code>' + D.hex(sn.addr) + '</code>。' +
              '这个地址和邻居毫无关系，<b>链表的"顺序"从来不由地址决定</b>。',
            vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04 }),
              D.v('s', D.hex(sn.addr), { type: 'LNode *', ref: sid, addr: 0x7FFC0C, state: 'active' })],
            stats: [D.stat('逻辑长度', len), D.stat('比较次数', cmps)]
          });

          sn.data = e;
          T.S({
            states: (function () { var s = {}; s[sid] = 'new'; return s; })(),
            lines: NL.L('s->data = e;'),
            note: '<code>s->data = ' + e + '</code>，数据域就位。',
            vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04 }),
              D.v('s', D.hex(sn.addr), { type: 'LNode *', ref: sid, addr: 0x7FFC0C })],
            stats: [D.stat('逻辑长度', len + 1), D.stat('比较次数', cmps)]
          });

          var oldNext = L.get(pid).next;
          sn.next = oldNext;
          T.setPtrs([{ name: 'p', node: pid, side: 'bottom' }, { name: 's', node: sid, side: 'top' }]);
          T.S({
            states: (function () { var s = {}; s[sid] = 'active'; s[pid] = 'active'; return s; })(),
            lines: NL.L('s->next = p->next;'),
            note: '<b>①</b> <code>s->next = p->next</code>：先让 s 记住 p 原来的后继' +
              (oldNext ? '（地址 <code>' + D.hex(L.addrOf(oldNext)) + '</code>）' : '（NULL）') +
              '。此时 s 已经接上了后半段，但前半段还没指向 s。',
            vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04 }),
              D.v('s', D.hex(sn.addr), { type: 'LNode *', ref: sid, addr: 0x7FFC0C })],
            stats: [D.stat('逻辑长度', len + 1), D.stat('比较次数', cmps)]
          });

          L.get(pid).next = sid;
          T.S({
            states: (function () { var s = {}; s[sid] = 'new'; return s; })(),
            lines: NL.L('p->next = s;'),
            note: '<b>②</b> <code>p->next = s</code>：前半段指向 s，插入完成。' +
              '整个插入只改动了 <b>2 个指针域</b>，没有搬动任何元素——这就是链式存储 O(1) 插入的由来。',
            vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04 })],
            stats: [D.stat('逻辑长度', len + 1), D.stat('比较次数', cmps), D.stat('移动元素', 0)]
          });
          return T.out;
        }
      },
      {
        label: '删除第 i 个结点',
        params: [D.param('i', 'i', 2, { type: 'number', min: 1, max: 5, width: 44 })],
        run: function (p) {
          var L = newListState();
          var T = chainSteps(L);
          ['a', 'b', 'c', 'd'].forEach(function (ch) {
            var id = L.nextId('N');
            L.mk(id, ch);
            var last = L.nodes[L.nodes.length - 2];
            last.next = id;
          });
          var i = parseInt(p.i, 10); if (isNaN(i)) i = 2;
          var len = 4;

          T.setPtrs([{ name: 'L', node: 'H' }, { name: 'p', node: 'H', side: 'bottom' }]);
          T.S({
            lines: NL.L('LNode *p = L; int j = 0;'),
            note: '删除第 ' + i + ' 个结点：先让 p 走到<b>第 i-1 个结点</b>，因为它才是要改链的地方。',
            vars: [D.v('p', D.hex(L.get('H').addr), { type: 'LNode *', ref: 'H', addr: 0x7FFC04, state: 'active' }),
              D.v('j', 0, { type: 'int', addr: 0x7FFC08 })],
            stats: [D.stat('逻辑长度', len), D.stat('比较次数', 0)]
          });

          if (i < 1 || i > len) {
            T.S({
              lines: NL.L('if (!(p->next) || j > i - 1)'),
              note: '<b>i 超出 [1, ' + len + ']，返回 ERROR。</b>',
              vars: [D.v('p', D.hex(L.get('H').addr), { type: 'LNode *', ref: 'H', addr: 0x7FFC04 })]
            });
            return T.out;
          }

          var pid = 'H', j = 0, cmps = 0;
          while (j < i - 1) {
            pid = L.get(pid).next; j++; cmps++;
            T.setPtrs([{ name: 'p', node: pid, side: 'bottom' }]);
            T.S({
              states: (function () { var s = {}; s[pid] = 'active'; return s; })(),
              lines: NL.L('while (p->next && j < i - 1)'),
              note: 'p 前进到 <code>' + D.hex(L.get(pid).addr) + '</code>，j = ' + j + '。',
              vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04, state: 'active' }),
                D.v('j', j, { type: 'int', addr: 0x7FFC08 })],
              stats: [D.stat('逻辑长度', len), D.stat('比较次数', cmps)]
            });
          }

          var qid = L.get(pid).next;
          T.setPtrs([{ name: 'p', node: pid, side: 'bottom' }, { name: 'q', node: qid, side: 'top' }]);
          T.S({
            states: (function () { var s = {}; s[qid] = 'active'; return s; })(),
            lines: NL.L('LNode *q = p->next;'),
            note: '<code>q = p->next</code>：q 指向要被删除的结点（地址 <code>' +
              D.hex(L.get(qid).addr) + '</code>）。必须在改链前先保存它，否则就再也找不到这块内存了。',
            vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04 }),
              D.v('q', D.hex(L.get(qid).addr), { type: 'LNode *', ref: qid, addr: 0x7FFC0C, state: 'active' })],
            stats: [D.stat('逻辑长度', len), D.stat('比较次数', cmps)]
          });

          var after = L.get(qid).next;
          L.get(pid).next = after;
          T.setPtrs([{ name: 'p', node: pid, side: 'bottom' }, { name: 'q', node: qid, side: 'top' }]);
          T.S({
            states: (function () { var s = {}; s[pid] = 'active'; s[qid] = 'dead'; return s; })(),
            lines: NL.L('p->next = q->next;'),
            note: '<code>p->next = q->next</code>：链从 p 直接跳到' +
              (after ? '地址 <code>' + D.hex(L.addrOf(after)) + '</code> 的结点' : ' NULL') +
              '，q 已经<b>脱离链路</b>了。',
            vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04 }),
              D.v('q', D.hex(L.get(qid).addr), { type: 'LNode *', ref: qid, addr: 0x7FFC0C })],
            stats: [D.stat('逻辑长度', len - 1), D.stat('比较次数', cmps)]
          });

          var delVal = L.get(qid).data;
          T.S({
            states: (function () { var s = {}; s[qid] = 'dead'; return s; })(),
            lines: NL.L('e = q->data;'),
            note: '取出被删的数据 <code>e = ' + delVal + '</code>。',
            vars: [D.v('q', D.hex(L.get(qid).addr), { type: 'LNode *', ref: qid, addr: 0x7FFC0C }),
              D.v('e', String(delVal), { type: 'ElemType', addr: 0x7FFC10 })],
            stats: [D.stat('逻辑长度', len - 1), D.stat('比较次数', cmps)]
          });

          L.free(qid);
          T.S({
            states: (function () { var s = {}; s[qid] = 'dead'; return s; })(),
            lines: NL.L('delete q;'),
            note: '<code>delete q</code>：这块 8 字节空间被还给系统，' +
              '<b>但里面的旧值（' + delVal + ' 和原来的地址）并没有被擦除</b>，只是不再属于链表。' +
              '下一次 <code>new</code> 很可能就申请到这块地址——这就是内存复用。',
            stats: [D.stat('逻辑长度', len - 1), D.stat('空间', 'O(n)'), D.stat('移动元素', 0)]
          });
          return T.out;
        }
      }
    ]
  });

  /* =========================================================
   * ③ 循环链表
   * ========================================================= */
  var CIR_CODE = [
    'typedef struct LNode {',
    '    ElemType      data;',
    '    struct LNode *next;',
    '} LNode, *LinkList;',
    '',
    '// 循环链表：尾结点的 next 指回头结点，整个表首尾相接',
    'void BuildCircle(LinkList &L) {',
    '    LNode *p = L;',
    '    while (p->next) p = p->next;   // 找到尾结点',
    '    p->next = L;                   // 尾 -> 头，成环',
    '}',
    '',
    '// 遍历：判定条件不再是 p != NULL，而是 p != L',
    'void Traverse(LinkList L) {',
    '    LNode *p = L->next;',
    '    while (p != L) {               // 回到头结点就停',
    '        visit(p->data);',
    '        p = p->next;',
    '    }',
    '}',
    '',
    '// 由于尾结点的 next 就是头指针，只存一个尾指针 rear',
    '// 就能 O(1) 取到表头 rear->next 和表尾 rear 本身',
    'LinkList Connect(LinkList Ta, LinkList Tb) {',
    '    LNode *p = Ta->next;           // 暂存 Ta 的头结点',
    '    Ta->next = Tb->next->next;     // Ta 尾接 Tb 首元结点',
    '    delete Tb->next;               // 释放 Tb 的头结点',
    '    Tb->next = p;                  // Tb 尾接 Ta 的头结点',
    '    return Tb;',
    '}'
  ].join('\n');
  var CI = D.code(CIR_CODE);

  var circular = D.register({
    id: 'circular', group: '线性表', title: '循环链表', tag: '链式存储',
    desc: '把尾结点的 <code>next</code> 指回头结点，链表就变成了一个环：' +
      '<b>从任意结点出发都能遍历全表</b>。代价是遍历的终止条件从 <code>p != NULL</code> 变成 <code>p != L</code>，' +
      '写错就会死循环——这是课堂上最常踩的坑。',
    code: CIR_CODE,
    ops: [
      {
        label: '建环并遍历（看回指箭头）',
        run: function () {
          var L = newListState();
          var T = chainSteps(L);
          var items = ['a', 'b', 'c'];
          var ids = [];
          items.forEach(function (ch) {
            var id = L.nextId('N');
            L.mk(id, ch);
            var last = L.nodes[L.nodes.length - 2];
            last.next = id;
            ids.push(id);
          });
          var tail = ids[ids.length - 1];

          T.setPtrs([{ name: 'L', node: 'H', side: 'top' }]);
          T.S({
            lines: CI.L('void BuildCircle'),
            note: '先有一个普通单链表：' + items.join(' → ') + '，尾结点的 next 是 <code>NULL</code>。',
            vars: [D.v('L', D.hex(L.get('H').addr), { type: 'LinkList', ref: 'H', addr: 0x7FFC00 })],
            stats: [D.stat('结点数', L.nodes.length), D.stat('成环', '否')]
          });

          T.setPtrs([{ name: 'p', node: 'H', side: 'bottom' }]);
          T.S({
            lines: CI.L('while (p->next) p = p->next;'),
            note: '从表头出发找尾结点：<b>循环链表建立之前</b>，终止条件还是 <code>p->next == NULL</code>。',
            vars: [D.v('p', D.hex(L.get('H').addr), { type: 'LNode *', ref: 'H', addr: 0x7FFC04, state: 'active' })],
            stats: [D.stat('结点数', L.nodes.length), D.stat('成环', '否')]
          });

          T.setPtrs([{ name: 'p', node: tail, side: 'bottom' }]);
          T.S({
            states: (function () { var s = {}; s[tail] = 'active'; return s; })(),
            lines: CI.L('while (p->next) p = p->next;'),
            note: 'p 走到尾结点，地址 <code>' + D.hex(L.get(tail).addr) + '</code>，它的 next 是 NULL。',
            vars: [D.v('p', D.hex(L.get(tail).addr), { type: 'LNode *', ref: tail, addr: 0x7FFC04 })],
            stats: [D.stat('结点数', L.nodes.length), D.stat('成环', '否')]
          });

          L.get(tail).next = 'H';
          T.setPtrs([{ name: 'p', node: tail, side: 'bottom' }, { name: 'L', node: 'H' }]);
          T.S({
            states: (function () { var s = {}; s[tail] = 'new'; return s; })(),
            lines: CI.L('p->next = L;'),
            note: '<code>p->next = L</code>：尾结点的指针域里存进了头结点的地址 <code>' +
              D.hex(L.get('H').addr) + '</code>。' +
              '存储视图里多出一条从最右边绕回最左边的箭头，<b>环就形成了</b>。',
            vars: [D.v('p', D.hex(L.get(tail).addr), { type: 'LNode *', ref: tail, addr: 0x7FFC04 }),
              D.v('L', D.hex(L.get('H').addr), { type: 'LinkList', ref: 'H', addr: 0x7FFC00 })],
            stats: [D.stat('结点数', L.nodes.length), D.stat('成环', '是')],
            caption: '逻辑结构：循环链表——尾结点回指头结点，不再有 NULL'
          });

          // 遍历
          var pid = L.get('H').next, cnt = 0;
          while (pid !== 'H' && cnt < 10) {
            T.setPtrs([{ name: 'p', node: pid, side: 'bottom' }]);
            T.S({
              states: (function () { var s = {}; s[pid] = 'active'; return s; })(),
              lines: CI.L('while (p != L)'),
              note: '访问第 ' + (cnt + 1) + ' 个结点 <code>' + L.get(pid).data + '</code>，' +
                '然后 <code>p = p->next</code>。终止条件写成 <code>p != L</code>——' +
                '因为这里<b>永远不会有 NULL</b>。',
              vars: [D.v('p', D.hex(L.get(pid).addr), { type: 'LNode *', ref: pid, addr: 0x7FFC04, state: 'active' }),
                D.v('L', D.hex(L.get('H').addr), { type: 'LinkList', ref: 'H', addr: 0x7FFC00 })],
              stats: [D.stat('已访问', cnt + 1), D.stat('成环', '是')]
            });
            pid = L.get(pid).next;
            cnt++;
          }
          T.setPtrs([{ name: 'p', node: 'H', side: 'bottom' }]);
          T.S({
            lines: CI.L('while (p != L)'),
            note: 'p 又回到了头结点 <code>' + D.hex(L.get('H').addr) + '</code>，' +
              '<code>p != L</code> 不再成立，遍历结束。若这里误写成 <code>p != NULL</code>，程序将<b>死循环</b>。',
            vars: [D.v('p', D.hex(L.get('H').addr), { type: 'LNode *', ref: 'H', addr: 0x7FFC04 })],
            stats: [D.stat('已访问', cnt), D.stat('成环', '是')]
          });
          return T.out;
        }
      }
    ]
  });

  /* =========================================================
   * ④ 双向链表
   * ========================================================= */
  var DU_CODE = [
    'typedef struct DuLNode {',
    '    ElemType         data;',
    '    struct DuLNode  *prior;   // 指向前驱',
    '    struct DuLNode  *next;    // 指向后继',
    '} DuLNode, *DuLinkList;',
    '',
    '// 在 p 所指结点之后插入 s',
    'Status ListInsert_DuL(DuLinkList &L, DuLinkList p, ElemType e) {',
    '    if (!p) return ERROR;',
    '    DuLNode *s = new DuLNode;',
    '    s->data  = e;',
    '    s->prior = p;             // ① s 的前驱',
    '    s->next  = p->next;       // ② s 的后继',
    '    if (p->next) p->next->prior = s;  // ③ 后继的前驱指向 s',
    '    p->next  = s;             // ④ p 的后继指向 s',
    '    return OK;',
    '}',
    '',
    '// 删除 p 所指结点',
    'Status ListDelete_DuL(DuLinkList &L, DuLinkList p) {',
    '    if (!p) return ERROR;',
    '    p->prior->next = p->next;',
    '    if (p->next) p->next->prior = p->prior;',
    '    delete p;',
    '    return OK;',
    '}'
  ].join('\n');
  var DU = D.code(DU_CODE);

  function duScene(L, opt) {
    opt = opt || {};
    var byId = {}, blocks = [];
    L.nodes.forEach(function (n) {
      var st = (L.states && L.states[n.id]) || 'normal';
      var isHead = n.id === 'H';
      blocks.push(D.blk(n.id, n.addr, [
        D.cell('prior', n.prior ? D.hex(L.addrOf(n.prior)) : 'NULL', { ref: n.prior, state: st }),
        D.cell('data', isHead ? '—' : String(n.data == null ? '?' : n.data), { state: st }),
        D.cell('next', n.next ? D.hex(L.addrOf(n.next)) : 'NULL', { ref: n.next, state: st })
      ], { state: st, tag: isHead ? '头结点' : '结点 ' + (n.data == null ? '?' : n.data) }));
      byId[n.id] = n;
    });
    // 逻辑顺序：双向都行，这里沿 next
    var order = [], id = 'H', guard = 0;
    while (id && guard++ < 40 && order.indexOf(id) < 0) {
      order.push(id);
      id = L.get(id) ? L.get(id).next : null;
    }
    var nodes = order.map(function (nid) {
      return {
        id: nid,
        label: nid === 'H' ? 'head' : String(L.get(nid).data),
        sub: D.hex(L.get(nid).addr),
        state: (L.states && L.states[nid]) || 'normal'
      };
    });
    var edges = [];
    for (var k = 0; k < order.length; k++) {
      var nd = L.get(order[k]);
      if (nd.next) edges.push({ from: nd.id, to: nd.next, kind: 'next' });
      if (nd.prior) edges.push({ from: nd.id, to: nd.prior, kind: 'prior' });
    }
    // 尚未接入双向链的孤立结点
    L.nodes.forEach(function (n) {
      if (order.indexOf(n.id) >= 0) return;
      var stx = (L.states && L.states[n.id]) || 'dim';
      nodes.push({
        id: n.id, label: String(n.data == null ? '?' : n.data),
        sub: D.hex(n.addr), state: stx === 'normal' ? 'dim' : stx
      });
    });
    var marks = (L.ptrs || []).map(function (p) {
      return { id: p.node, text: p.name, side: p.side || 'top' };
    });
    return {
      blocks: blocks,
      logic: {
        kind: 'list', nodes: nodes, edges: edges, marks: marks,
        caption: '逻辑结构：双向链表——每个结点有两条链，可进可退'
      }
    };
  }

  function duSteps(L) {
    var out = [];
    return {
      out: out,
      S: function (o) {
        if (o.states) for (var k in o.states) L.states[k] = o.states[k];
        var sc = duScene(L);
        out.push(D.snap({
          blocks: sc.blocks, logic: sc.logic,
          lines: o.lines, note: o.note, vars: o.vars || [], stats: o.stats || []
        }));
      },
      clear: function () { L.states = {}; },
      ptrs: function (a) { L.ptrs = a || []; }
    };
  }

  var doubleList = D.register({
    id: 'double', group: '线性表', title: '双向链表', tag: '链式存储',
    desc: '双向链表的结点多了一个 <code>prior</code> 指针域，代价是<b>每个结点多 4 字节</b>，' +
      '收益是求前驱 O(1)。插入时要改 <b>4 个</b>指针域，而且顺序不能乱；' +
      '存储视图里能看到每个结点有两条互相相反的箭头。',
    code: DU_CODE,
    ops: [
      {
        label: '在结点 b 之后插入 x',
        run: function () {
          var pool = D.pool({ align: 24, start: 0x0F80, count: 20, seed: 23 });
          var nodes = [], byId = {}, seq = 0;
          function mk(id, data) {
            var n = { id: id, addr: pool.alloc(), data: data, prior: null, next: null };
            nodes.push(n); byId[id] = n; return n;
          }
          var h = mk('H', null);
          var a = mk('Na', 'a'), b = mk('Nb', 'b'), c = mk('Nc', 'c');
          h.next = 'Na'; a.prior = 'H'; a.next = 'Nb'; b.prior = 'Na'; b.next = 'Nc'; c.prior = 'Nb';

          var L = {
            nodes: nodes, states: {}, ptrs: [],
            get: function (id) { return byId[id]; },
            addrOf: function (id) { return byId[id] ? byId[id].addr : 0; }
          };
          var T = duSteps(L);

          T.ptrs([{ name: 'L', node: 'H', side: 'top' }, { name: 'p', node: 'Nb', side: 'bottom' }]);
          T.S({
            lines: DU.L('DuLNode *s = new DuLNode;'),
            note: '现有双向链表 <code>head ⇄ a ⇄ b ⇄ c</code>。要在结点 b（地址 <code>' +
              D.hex(byId.Nb.addr) + '</code>）之后插入 x。每个结点占 <b>12 字节</b>：prior + data + next。',
            vars: [D.v('L', D.hex(h.addr), { type: 'DuLinkList', ref: 'H', addr: 0x7FFC00 }),
              D.v('p', D.hex(byId.Nb.addr), { type: 'DuLinkList', ref: 'Nb', addr: 0x7FFC04, state: 'active' })],
            stats: [D.stat('结点数', 4), D.stat('每结点', '12 B')]
          });

          var s = mk('Ns', 'x');
          T.ptrs([{ name: 'p', node: 'Nb', side: 'bottom' }, { name: 's', node: 'Ns', side: 'top' }]);
          T.S({
            states: { Ns: 'new' },
            lines: DU.L('s->data  = e;'),
            note: '申请新结点：地址 <code>' + D.hex(s.addr) + '</code>，先填数据域。' +
              '此刻它的两个指针域都还是随机值，<b>不能拿来用</b>。',
            vars: [D.v('p', D.hex(byId.Nb.addr), { type: 'DuLinkList', ref: 'Nb', addr: 0x7FFC04 }),
              D.v('s', D.hex(s.addr), { type: 'DuLinkList', ref: 'Ns', addr: 0x7FFC08, state: 'active' })],
            stats: [D.stat('结点数', 5), D.stat('每结点', '12 B')]
          });

          s.prior = 'Nb';
          T.clear(); T.S({ states: { Ns: 'active' },
            lines: DU.L('s->prior = p;'),
            note: '<b>①</b> <code>s->prior = p</code>：s 记住它的前驱是 b。',
            vars: [D.v('s', D.hex(s.addr), { type: 'DuLinkList', ref: 'Ns', addr: 0x7FFC08 })],
            stats: [D.stat('已改指针', 1), D.stat('共需', 4)] });

          s.next = b.next;
          T.clear(); T.S({ states: { Ns: 'active' },
            lines: DU.L('s->next  = p->next;'),
            note: '<b>②</b> <code>s->next = p->next</code>：s 记住它的后继是 c。' +
              '此时 s 已经双向接上了，但 b 和 c 还都不知道 s 的存在。',
            vars: [D.v('s', D.hex(s.addr), { type: 'DuLinkList', ref: 'Ns', addr: 0x7FFC08 })],
            stats: [D.stat('已改指针', 2), D.stat('共需', 4)] });

          c.prior = 'Ns';
          T.clear(); T.S({ states: { Ns: 'active', Nc: 'active' },
            lines: DU.L('if (p->next) p->next->prior = s;'),
            note: '<b>③</b> <code>p->next->prior = s</code>：让 c 的前驱指向 s。' +
              '<b>这一步必须在 ④ 之前</b>，否则 <code>p->next</code> 已经被改掉，就找不到 c 了。',
            vars: [D.v('s', D.hex(s.addr), { type: 'DuLinkList', ref: 'Ns', addr: 0x7FFC08 })],
            stats: [D.stat('已改指针', 3), D.stat('共需', 4)] });

          b.next = 'Ns';
          T.ptrs([{ name: 'p', node: 'Nb', side: 'bottom' }, { name: 's', node: 'Ns', side: 'top' }]);
          T.S({
            states: { Ns: 'new' },
            lines: DU.L('p->next  = s;'),
            note: '<b>④</b> <code>p->next = s</code>：b 的后继指向 s。四个指针改完，' +
              '现在 <code>head ⇄ a ⇄ b ⇄ x ⇄ c</code> 双向连通。',
            vars: [D.v('s', D.hex(s.addr), { type: 'DuLinkList', ref: 'Ns', addr: 0x7FFC08 })],
            stats: [D.stat('已改指针', 4), D.stat('共需', 4), D.stat('每结点', '12 B')] });

          return T.out;
        }
      }
    ]
  });

  /* =========================================================
   * ⑤ 静态链表
   * ========================================================= */
  var ST_CODE = [
    '#define MAXSIZE 8',
    'typedef struct {',
    '    ElemType data;',
    '    int      cur;    // 存"下一个元素的下标"，不是地址！',
    '} component, SLinkList[MAXSIZE];',
    '',
    '// 静态链表用数组模拟链表，游标代替指针',
    '// 优点：在不支持指针的语言里也能实现链式结构',
    '// 缺点：容量固定，且失去了"动态申请"的灵活性',
    '',
    'int LocateElem_SL(SLinkList S, ElemType e) {',
    '    int i = S[0].cur;                 // 0 号单元相当于"头指针"',
    '    while (i && S[i].data != e)',
    '        i = S[i].cur;                 // 沿下标跳转',
    '    return i;',
    '}',
    '',
    '// 初始化：把所有单元串成一条"备用链表"',
    'void InitSpace_SL(SLinkList &space) {',
    '    for (int i = 0; i < MAXSIZE - 1; ++i)',
    '        space[i].cur = i + 1;         // 每个单元指向下一个',
    '    space[MAXSIZE - 1].cur = 0;   // 末单元指向 0 表示结束',
    '}'
  ].join('\n');
  var ST = D.code(ST_CODE);

  var ST_BASE = 0x1000;

  function staticScene(m, opt) {
    opt = opt || {};
    var MAX = 8;
    var blocks = [], cells = [];
    for (var k = 0; k < MAX; k++) {
      var sl = m.slots[k];
      var st = (m.states || {})[k] || (sl.used ? 'normal' : 'dim');
      blocks.push(D.blk('s' + k, ST_BASE + k * 8, [
        D.cell('data', sl.used ? String(sl.data) : '—', { state: st }),
        D.cell('cur', sl.cur == null ? '—' : String(sl.cur), {
          ref: sl.cur == null ? null : ('s' + sl.cur), state: st
        })
      ], {
        state: st, perCellAddr: true,
        tag: '[' + k + ']' + (k === 0 ? ' 头结点' : '')
      }));
    }
    // 逻辑顺序
    var order = [], id = 0, guard = 0;
    while (id != null && guard++ < 20 && order.indexOf(id) < 0) {
      order.push(id);
      id = m.slots[id].cur;
    }
    var nodes = order.map(function (k2) {
      return {
        id: 's' + k2,
        label: k2 === 0 ? 'head' : String(m.slots[k2].data),
        sub: '[' + k2 + ']',
        state: (m.states || {})[k2] || 'normal'
      };
    });
    var edges = [];
    for (var q = 0; q + 1 < order.length; q++) {
      edges.push({ from: 's' + order[q], to: 's' + order[q + 1], kind: 'cur' });
    }
    var marks = (m.marks || []);
    return {
      blocks: blocks,
      logic: {
        kind: 'list', nodes: nodes, edges: edges, marks: marks,
        caption: '逻辑结构：静态链表——游标存的是数组下标（' +
          order.join(' → ') + '）'
      }
    };
  }

  var staticList = D.register({
    id: 'staticlist', group: '线性表', title: '静态链表', tag: '顺序+链式',
    desc: '静态链表把链表「装进」一个数组：用 <b>游标 cur 存下一个元素的下标</b>，' +
      '而不是存地址。存储视图里块是<b>连续</b>的（因为就是一个数组），' +
      '但逻辑顺序完全由 cur 决定——这正好把「物理连续」和「逻辑有序」拆开来讲。',
    code: ST_CODE,
    ops: [
      {
        label: '建立静态链表并遍历',
        run: function () {
          var slots = [];
          for (var k = 0; k < 8; k++) slots.push({ data: '—', cur: null, used: false });
          slots[0] = { data: '—', cur: null, used: true };
          var m = { slots: slots, states: {}, marks: [] };
          var out = [];
          function S(o) {
            if (o.marks) m.marks = o.marks;
            var sc = staticScene(m, {});
            out.push(D.snap({
              blocks: sc.blocks, logic: sc.logic, lines: o.lines, note: o.note,
              vars: o.vars || [], stats: o.stats || []
            }));
          }

          S({
            lines: ST.L('void InitSpace_SL'),
            note: '静态链表就是一个普通数组 <code>SLinkList S</code>：每个单元 8 字节（data 4 + cur 4），' +
              '<b>地址是连续的</b>。0 号单元当"头结点"用，它的 cur 就是链表的"头指针"。',
            vars: [D.v('i', '—', { type: 'int', addr: 0x7FFC00 })],
            stats: [D.stat('容量', 8), D.stat('逻辑长度', 0)]
          });

          // 用游标串起 3 个数据单元
          var values = ['a', 'b', 'c'];
          var prev = 0;
          values.forEach(function (ch, idx) {
            var slot = idx + 1;
            slots[slot].data = ch; slots[slot].used = true;
            slots[prev].cur = slot;
            m.states = {};
            m.states[slot] = 'new'; m.states[prev] = 'active';
            S({
              lines: ST.L('space[i].cur = i + 1;'),
              note: '把 <code>' + ch + '</code> 放进下标 <b>' + slot + '</b> 的单元，' +
                '并让上一单元的游标指向它：<code>S[' + prev + '].cur = ' + slot + '</code>。' +
                '注意 cur 里存的是<b>下标 ' + slot + '</b>，不是地址 <code>' +
                D.hex(ST_BASE + slot * 8) + '</code>。',
              vars: [D.v('i', slots[prev].cur, { type: 'int', addr: 0x7FFC00, state: 'active' })],
              stats: [D.stat('容量', 8), D.stat('逻辑长度', idx + 1)]
            });
            prev = slot;
          });
          slots[prev].cur = 0;
          m.states = {}; m.states[prev] = 'new'; m.states[0] = 'active';
          S({
            lines: ST.L('space[MAXSIZE - 1].cur = 0;'),
            note: '最后一个数据单元的 cur 写 <b>0</b> 表示链表结束（对应指针里的 NULL）。' +
              '现在整条链是 <code>0 → 1 → 2 → 3</code>，逻辑顺序由游标决定。',
            stats: [D.stat('容量', 8), D.stat('逻辑长度', 3)]
          });

          // 遍历
          var i2 = slots[0].cur, cnt = 0;
          while (i2 && cnt < 10) {
            m.states = {}; m.states[i2] = 'active';
            S({
              lines: ST.L('while (i && S[i].data != e)'),
              note: '沿游标跳动：<code>i = S[' + i2 + '].cur = ' + slots[i2].cur + '</code>，' +
                '访问到 <code>' + slots[i2].data + '</code>。' +
                '由于每跳一次都要<b>先读内存再按值寻址</b>，静态链表同样不能随机存取。',
              vars: [D.v('i', i2, { type: 'int', addr: 0x7FFC00, state: 'active' })],
              stats: [D.stat('已访问', cnt + 1), D.stat('逻辑长度', 3)]
            });
            i2 = slots[i2].cur; cnt++;
          }
          m.states = {};
          S({
            lines: ST.L('return i;'),
            note: '走到 0 结束。<b>对比一下</b>：物理上 a、b、c 就在相邻的三个单元里，' +
              '但程序只知道 cur 里的下标，<b>不知道也无法使用这种相邻性</b>——' +
              '这就是"逻辑结构"与"存储结构"分离的直接体现。',
            stats: [D.stat('已访问', cnt), D.stat('逻辑长度', 3), D.stat('空间', '固定 8 单元')]
          });
          return out;
        }
      }
    ]
  });

})();
