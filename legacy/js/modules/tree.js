/* ============================================================
 * modules/tree.js —— 第 6 章 树和二叉树
 *   同一棵二叉树的三种存储形态，横向对比：
 *     ① 二叉链表  lchild | data | rchild        （12 字节/结点）
 *     ② 三叉链表  lchild | data | rchild | parent（16 字节/结点）
 *     ③ 顺序存储  完全二叉树的数组表示，2i / 2i+1
 *   ④ 线索二叉树 ltag / rtag 复用空指针域
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  var TREE = {
    A: { l: 'B', r: 'C', d: 'A' },
    B: { l: 'D', r: 'E', d: 'B' },
    C: { l: 'F', r: null, d: 'C' },
    D: { l: null, r: null, d: 'D' },
    E: { l: null, r: null, d: 'E' },
    F: { l: null, r: null, d: 'F' }
  };
  var ORDER = ['A', 'B', 'C', 'D', 'E', 'F'];
  var ROOT = 'A';

  /* 地址：二叉链表 12 字节/结点，三叉链表 16 字节/结点，都用打散的地址池 */
  var P12 = D.pool({ align: 28, start: 0x0F80, count: 12, seed: 41 });
  var P16 = D.pool({ align: 40, start: 0x0F80, count: 12, seed: 53 });
  var ADDR12 = {}, ADDR16 = {}, ADDRSEQ = {}, SEQ_BASE = 0x1000;
  ORDER.forEach(function (k, i) {
    ADDR12[k] = P12.alloc();
    ADDR16[k] = P16.alloc();
    ADDRSEQ[k] = SEQ_BASE + SEQ_IDX(k) * 4;
  });
  function SEQ_IDX(k) { return ORDER.indexOf(k) + 1; }

  var BI_CODE = [
    'typedef struct BiTNode {',
    '    ElemType          data;    // 数据域',
    '    struct BiTNode   *lchild;  // 指向左孩子',
    '    struct BiTNode   *rchild;  // 指向右孩子',
    '} BiTNode, *BiTree;            // 一个结点占 12 字节',
    '',
    '// 先序遍历：根 → 左 → 右',
    'void PreOrder(BiTree T) {',
    '    if (T) {',
    '        visit(T);              // 先序：先访问根',
    '        PreOrder(T->lchild);   // 递归左子树',
    '        PreOrder(T->rchild);   // 递归右子树',
    '    }',
    '}',
    '',
    '// 中序遍历：左 → 根 → 右',
    'void InOrder(BiTree T) {',
    '    if (T) {',
    '        InOrder(T->lchild);',
    '        visit(T);              // 中序：左子树回来后访问根',
    '        InOrder(T->rchild);',
    '    }',
    '}',
    '',
    '// 后序遍历：左 → 右 → 根',
    'void PostOrder(BiTree T) {',
    '    if (T) {',
    '        PostOrder(T->lchild);',
    '        PostOrder(T->rchild);',
    '        visit(T);              // 后序：最后访问根',
    '    }',
    '}',
    '',
    '// 三叉链表：在二叉链表基础上增加 parent 域，求双亲 O(1)',
    'typedef struct TriTNode {',
    '    ElemType           data;',
    '    struct TriTNode   *lchild, *rchild, *parent;   // 16 字节',
    '} TriTNode, *TriTree;',
    '',
    '// 顺序存储：按完全二叉树的层序把结点放进一维数组',
    '// 结点 T[i] 的左孩子是 T[2i]，右孩子是 T[2i+1]',
    '// 非完全二叉树会浪费大量空间（最坏退化成 2^n）'
  ].join('\n');
  var BI = D.code(BI_CODE);

  /* ---------------- 场景构造 ---------------- */

  function treeScene(mode, states, opt) {
    opt = opt || {};
    states = states || {};
    var blocks = [], vars = [], edges = [], nodes = [], i;

    function st(k) { return states[k] || 'normal'; }

    if (mode === 'seq') {
      // 顺序存储：i = 1..7，每个下标一个 4 字节单元
      var maxIdx = 7;
      for (var t = 1; t <= maxIdx; t++) {
        var key = ORDER[t - 1];
        blocks.push(D.blk('S' + t, SEQ_BASE + (t - 1) * 4, [
          D.cell('elem', key || '·', {
            id: 'q' + t, addr: SEQ_BASE + (t - 1) * 4,
            state: key ? st(key) : 'empty'
          })
        ], {
          role: 'arr', cols: 1, perCellAddr: true,
          tag: 'i=' + t, state: key ? st(key) : 'empty'
        }));
      }
      ORDER.forEach(function (k) {
        nodes.push({ id: k, label: TREE[k].d, sub: '[' + SEQ_IDX(k) + ']', state: st(k) });
      });
      vars = [D.v('T', D.hex(SEQ_BASE), { type: 'BiTree', ref: 'S1', addr: 0x7FFC00 })];
    } else {
      var three = mode === 'tri';
      var A = three ? ADDR16 : ADDR12;
      ORDER.forEach(function (k) {
        var nd = TREE[k];
        var cells = [
          D.cell('lchild', nd.l ? D.hex(A[nd.l]) : 'NULL', { ref: nd.l, state: st(k) }),
          D.cell('data', nd.d, { state: st(k) }),
          D.cell('rchild', nd.r ? D.hex(A[nd.r]) : 'NULL', { ref: nd.r, state: st(k) })
        ];
        if (three) cells.push(D.cell('parent', parentOf(k) ? D.hex(A[parentOf(k)]) : 'NULL',
          { ref: parentOf(k), state: st(k) }));
        blocks.push(D.blk(k, A[k], cells, {
          state: st(k), tag: '结点 ' + nd.d + (three ? '（16 B）' : '（12 B）')
        }));
        nodes.push({ id: k, label: nd.d, sub: D.hex(A[k]), state: st(k) });
      });
      vars = [D.v('T', D.hex(A[ROOT]), { type: 'BiTree', ref: ROOT, addr: 0x7FFC00, state: 'active' })];
    }

    ORDER.forEach(function (k) {
      var nd = TREE[k];
      if (nd.l) edges.push({ from: k, to: nd.l, kind: 'lchild' });
      if (nd.r) edges.push({ from: k, to: nd.r, kind: 'rchild' });
    });

    var marks = (opt.marks || []).map(function (m) {
      return { id: m.id, text: m.text, side: m.side || 'bottom' };
    });

    return {
      blocks: blocks, vars: vars,
      logic: {
        kind: 'tree', nodes: nodes, edges: edges, root: ROOT, marks: marks,
        caption: opt.caption || ('逻辑结构：同一棵二叉树（' + (mode === 'seq' ? '顺序存储' :
          mode === 'tri' ? '三叉链表' : '二叉链表') + '）')
      }
    };
  }

  function parentOf(k) {
    for (var p in TREE) {
      if (TREE[p].l === k || TREE[p].r === k) return p;
    }
    return null;
  }

  /* ---------------- 遍历 ---------------- */

  function traversal(kind) {
    var out = [], seq = [];
    var VISIT = {
      pre: '// 先序：先访问根',
      in: '// 中序：左子树回来后访问根',
      post: '// 后序：最后访问根'
    };
    var done = {};

    function S(o) {
      var sc = treeScene('link', o.states, o.opt || {});
      out.push(D.snap({
        blocks: sc.blocks, vars: sc.vars, logic: sc.logic,
        lines: o.lines, note: o.note,
        stats: o.stats || [
          D.stat('访问序列', seq.join(' ') || '—'),
          D.stat('已访问', seq.length + ' / 6')
        ]
      }));
    }

    function walk(k) {
      if (!k) return;
      var nd = TREE[k];
      if (kind === 'pre') {
        seq.push(nd.d); done[k] = 1;
        S({
          states: (function () { var s = {}; for (var d in done) s[d] = 'done'; s[k] = 'active'; return s; })(),
          lines: BI.L(VISIT.pre),
          note: '<b>先序</b>：先访问根 <code>' + nd.d + '</code> —— 它存放在地址 <code>' +
            D.hex(ADDR12[k]) + '</code> 的结点里。访问序列：<code>' + seq.join(' ') + '</code>。',
          opt: { marks: [{ id: k, text: 'visit', side: 'bottom' }] }
        });
      }
      walk(nd.l);
      if (kind === 'in') {
        seq.push(nd.d); done[k] = 1;
        S({
          states: (function () { var s = {}; for (var d in done) s[d] = 'done'; s[k] = 'active'; return s; })(),
          lines: BI.L(VISIT.in),
          note: '<b>中序</b>：左子树走完了，回来访问根 <code>' + nd.d + '</code>。' +
            '访问序列：<code>' + seq.join(' ') + '</code>。',
          opt: { marks: [{ id: k, text: 'visit', side: 'bottom' }] }
        });
      }
      walk(nd.r);
      if (kind === 'post') {
        seq.push(nd.d); done[k] = 1;
        S({
          states: (function () { var s = {}; for (var d in done) s[d] = 'done'; s[k] = 'active'; return s; })(),
          lines: BI.L(VISIT.post),
          note: '<b>后序</b>：左右子树都走完了，最后访问根 <code>' + nd.d + '</code>。' +
            '访问序列：<code>' + seq.join(' ') + '</code>。',
          opt: { marks: [{ id: k, text: 'visit', side: 'bottom' }] }
        });
      }
    }

    var nameMap = { pre: '先序（根-左-右）', in: '中序（左-根-右）', post: '后序（左-右-根）' };
    S({
      lines: BI.L(kind === 'pre' ? 'void PreOrder' : kind === 'in' ? 'void InOrder' : 'void PostOrder'),
      note: '开始 <b>' + nameMap[kind] + '</b> 遍历。递归函数每进入一层就在<b>系统栈</b>上压入一个栈帧，' +
        '所以递归深度决定了额外的空间开销。存储视图是<b>二叉链表</b>：每个结点 12 字节，地址离散。',
      states: {}
    });
    walk(ROOT);

    S({
      lines: [],
      note: '遍历结束，访问序列为 <code>' + seq.join(' ') + '</code>。' +
        '请对照存储视图再看一遍：这个访问顺序和结点在内存中的<b>地址顺序</b>毫无关系——' +
        '它是靠 lchild / rchild 两个指针域"走"出来的。',
      states: (function () { var s = {}; for (var d in done) s[d] = 'done'; return s; })(),
      stats: [D.stat('访问序列', seq.join(' ')), D.stat('结点数', 6), D.stat('类型', nameMap[kind])]
    });
    return out;
  }

  var bitree = D.register({
    id: 'bitree', group: '树与二叉树', title: '二叉链表 · 遍历', tag: '链式存储',
    desc: '二叉树最常用的存储结构是<b>二叉链表</b>：每个结点有 <code>lchild | data | rchild</code> 三个域。' +
      '注意逻辑视图的树形和存储视图的地址是<b>完全脱钩</b>的——树的"父子关系"只存在于两个指针域里。' +
      '三种遍历的差别，仅仅在于 <code>visit(T)</code> 这一行放在递归的哪个位置。',
    code: BI_CODE,
    ops: [
      { label: '先序遍历（根-左-右）', run: function () { return traversal('pre'); } },
      { label: '中序遍历（左-根-右）', run: function () { return traversal('in'); } },
      { label: '后序遍历（左-右-根）', run: function () { return traversal('post'); } }
    ]
  });

  /* ---------------- 三叉链表 ---------------- */
  var tri = D.register({
    id: 'trilist', group: '树与二叉树', title: '三叉链表（求双亲）', tag: '链式存储',
    desc: '二叉链表想找某个结点的双亲，只能<b>从根开始搜整棵树</b>，O(n)。' +
      '三叉链表多加一个 <code>parent</code> 域（每结点从 12 字节涨到 16 字节），' +
      '换来 <b>O(1) 求双亲</b>。这是「空间换时间」最直白的一个例子。',
    code: BI_CODE,
    ops: [
      {
        label: '求结点 X 的双亲',
        params: [D.param('k', '结点', 'D', { width: 44 })],
        run: function (p) {
          var k = String(p.k || 'D').trim().toUpperCase().charAt(0);
          if (!TREE[k]) k = 'D';
          var out = [];
          function S(o) {
            var sc = treeScene('tri', o.states, o.opt || {});
            out.push(D.snap({
              blocks: sc.blocks, vars: sc.vars, logic: sc.logic,
              lines: o.lines, note: o.note,
              stats: o.stats || []
            }));
          }
          S({
            lines: BI.L('} TriTNode, *TriTree;'),
            note: '这是<b>三叉链表</b>：每个结点 4 个域 = 16 字节。比二叉链表多花 4 字节/结点，' +
              '但每个结点都知道自己的双亲在哪。存储视图里紫色格子就是 <code>parent</code> 域。',
            stats: [D.stat('结点数', 6), D.stat('每结点', '16 B'),
            D.stat('总空间', (6 * 16) + ' B')]
          });

          var par = parentOf(k);
          S({
            states: (function () { var s = {}; s[k] = 'active'; return s; })(),
            lines: BI.L('struct TriTNode   *lchild, *rchild, *parent;'),
            note: '现在要找结点 <code>' + TREE[k].d + '</code>（地址 <code>' + D.hex(ADDR16[k]) +
              '</code>）的双亲。三叉链表不需要从根搜索，直接读它的 <code>parent</code> 域即可。',
            opt: { marks: [{ id: k, text: 'p', side: 'bottom' }] },
            stats: [D.stat('当前结点', TREE[k].d), D.stat('访问次数', 0)]
          });

          if (!par) {
            S({
              states: (function () { var s = {}; s[k] = 'active'; return s; })(),
              lines: [],
              note: '它的 <code>parent</code> 域是 <code>NULL</code> —— 说明 <code>' + TREE[k].d +
                '</code> 就是<b>根结点</b>，没有双亲。',
              stats: [D.stat('当前结点', TREE[k].d), D.stat('结果', '根结点')]
            });
            return out;
          }

          S({
            states: (function () { var s = {}; s[k] = 'active'; s[par] = 'new'; return s; })(),
            lines: [],
            note: '读 <code>' + TREE[k].d + '->parent</code> = <code>' + D.hex(ADDR16[par]) +
              '</code>，直接跳到了结点 <code>' + TREE[par].d + '</code>。' +
              '<b>一步到位，O(1)</b>。注意 parent 域里存的也是一个<b>地址</b>，' +
              '所以存储视图里多了一条向上的紫色箭头。',
            opt: { marks: [{ id: par, text: '双亲', side: 'bottom' }] },
            stats: [D.stat('当前结点', TREE[k].d), D.stat('双亲', TREE[par].d),
            D.stat('访问次数', 1)]
          });

          S({
            states: (function () { var s = {}; s[k] = 'active'; s[par] = 'new'; return s; })(),
            lines: [],
            note: '<b>代价对比</b>：二叉链表求双亲要从根开始搜整棵树，最坏 O(n)；' +
              '三叉链表 O(1)，但每个结点多 4 字节（6 个结点多花 24 字节）。' +
              '教材在 6.3.3 把两种结构并列给出，就是为了让你自己权衡。',
            stats: [D.stat('二叉链表求双亲', 'O(n)'), D.stat('三叉链表求双亲', 'O(1)'),
            D.stat('额外空间', '+4 B/结点')]
          });
          return out;
        }
      }
    ]
  });

  /* ---------------- 顺序存储 ---------------- */
  var seqTree = D.register({
    id: 'seqtree', group: '树与二叉树', title: '顺序存储（完全二叉树）', tag: '顺序存储',
    desc: '把完全二叉树按<b>层序</b>塞进一维数组：结点 <code>T[i]</code> 的左孩子是 <code>T[2i]</code>、' +
      '右孩子是 <code>T[2i+1]</code>、双亲是 <code>T[i/2]</code>。<b>不用一个指针</b>，' +
      '但非完全二叉树会浪费大量空间——一棵退化成链的树需要 2ⁿ 个单元。',
    code: BI_CODE,
    ops: [
      {
        label: '顺序存储 + 层次遍历',
        run: function () {
          var out = [], seq = [], done = {};
          function S(o) {
            var sc = treeScene('seq', o.states, o.opt || {});
            out.push(D.snap({
              blocks: sc.blocks, vars: sc.vars, logic: sc.logic,
              lines: o.lines, note: o.note,
              stats: o.stats || [
                D.stat('访问序列', seq.join(' ') || '—'),
                D.stat('已访问', seq.length + ' / 6')
              ]
            }));
          }

          S({
            lines: BI.L('// 结点 T[i] 的左孩子是 T[2i]'),
            note: '顺序存储：按<b>层序</b>把结点放进一维数组，<b>下标从 1 开始</b>（这样 2i 才好算）。' +
              '存储视图里 6 个 4 字节单元连续排列，第 7 格空着。' +
              '所有<b>指针域都没有了</b>——孩子的位置全靠下标算出来。',
            stats: [D.stat('数组长度', 7), D.stat('有效结点', 6), D.stat('指针域', '0 个')]
          });

          for (var i = 1; i <= 7; i++) {
            var k = ORDER[i - 1];
            if (!k) {
              S({
                states: (function () { var s = {}; for (var d in done) s[d] = 'done'; return s; })(),
                lines: BI.L('// 结点 T[i] 的左孩子是 T[2i]'),
                note: '下标 <b>7</b> 是空的（这棵树只有 6 个结点）。' +
                  '如果它是一棵<b>非完全二叉树</b>，中间还会出现大量这样的空洞，' +
                  '越接近"链状"，浪费越严重——最坏需要 2ⁿ 个单元。',
                stats: [D.stat('访问序列', seq.join(' ')), D.stat('空洞', '1 个')]
              });
              continue;
            }
            seq.push(TREE[k].d); done[k] = 1;
            var kids = [];
            if (TREE[k].l) kids.push('T[' + i * 2 + ']=' + TREE[TREE[k].l].d);
            if (TREE[k].r) kids.push('T[' + i * 2 + 1 + ']=' + (TREE[TREE[k].r] ? TREE[TREE[k].r].d : '空'));
            S({
              states: (function () { var s = {}; for (var d in done) s[d] = 'done'; s[k] = 'active'; return s; })(),
              lines: BI.L('// 结点 T[i] 的左孩子是 T[2i]'),
              note: '访问 <code>T[' + i + '] = ' + TREE[k].d + '</code>，地址 <code>' +
                D.hex(SEQ_BASE + (i - 1) * 4) + '</code>。它的孩子位置由下标直接算出：' +
                (kids.length ? '<code>' + kids.join('</code>、<code>') + '</code>' : '没有孩子（2i > 6）') + '。' +
                '<b>完全不需要读指针</b>。',
              opt: { marks: [{ id: k, text: 'T[' + i + ']', side: 'bottom' }] },
              stats: [D.stat('访问序列', seq.join(' ')), D.stat('当前下标', i),
              D.stat('左孩子', 'T[' + (2 * i) + ']')]
            });
          }

          S({
            lines: [],
            note: '层次遍历结束：<code>' + seq.join(' ') + '</code>。' +
              '<b>小结</b>：完全二叉树用顺序存储是零浪费的，还天然支持"按层访问"；' +
              '但一般二叉树用它就要预留空洞，所以实际工程里二叉树<b>默认用二叉链表</b>。',
            states: (function () { var s = {}; for (var d in done) s[d] = 'done'; return s; })(),
            stats: [D.stat('访问序列', seq.join(' ')), D.stat('空间浪费', '1/7'),
            D.stat('指针开销', '0 字节')]
          });
          return out;
        }
      }
    ]
  });

  /* ---------------- 线索二叉树 ---------------- */
  var TH_CODE = [
    'typedef struct BiThrNode {',
    '    ElemType            data;',
    '    struct BiThrNode   *lchild, *rchild;',
    '    int                 ltag, rtag;    // 标志域，各占 4 字节',
    '} BiThrNode, *BiThrTree;               // 一个结点 20 字节',
    '',
    '// 中序线索化：把 n+1 个空指针域改造成"线索"',
    'void InThreading(BiThrTree p) {',
    '    if (p) {',
    '        InThreading(p->lchild);        // 左子树线索化',
    '        if (!p->lchild) {              // 左孩子为空',
    '            p->ltag = 1;               // 标记为线索',
    '            p->lchild = pre;           // 指向前驱',
    '        }',
    '        if (pre && !pre->rchild) {     // 前驱的右孩子为空',
    '            pre->rtag = 1;',
    '            pre->rchild = p;           // 后继线索',
    '        }',
    '        pre = p;',
    '        InThreading(p->rchild);',
    '    }',
    '}',
    '',
    '// 线索化之后，中序遍历不再需要栈，也不需要递归——',
    '// 顺着 rchild 线索就能一直走到最后一个结点'
  ].join('\n');
  var TH = D.code(TH_CODE);

  var threaded = D.register({
    id: 'threaded', group: '树与二叉树', title: '线索二叉树', tag: '空间复用',
    desc: '一棵有 n 个结点的二叉树，共 2n 个指针域，其中 <b>n+1 个是空的</b>（浪费）。' +
      '线索化就是把这些空指针域<b>改造成指向前驱/后继的线索</b>，' +
      '于是中序遍历不再需要栈。代价是每个结点加两个 <code>tag</code> 来说明"这个指针域到底存的是什么"。',
    code: TH_CODE,
    ops: [
      {
        label: '中序线索化并沿线遍历',
        run: function () {
          // 中序序列：D B E A F C
          var IN = ['D', 'B', 'E', 'A', 'F', 'C'];
          var pred = {}, succ = {};
          for (var i = 0; i < IN.length; i++) {
            pred[IN[i]] = i > 0 ? IN[i - 1] : null;
            succ[IN[i]] = i < IN.length - 1 ? IN[i + 1] : null;
          }

          var out = [];
          var lt = {}, rt = {}, lref = {}, rref = {}, states = {};

          function scene(opt) {
            opt = opt || {};
            var blocks = [], nodes = [], edges = [];
            ORDER.forEach(function (k) {
              var nd = TREE[k];
              var st = states[k] || 'normal';
              // tag = 1 时指针域里存的是线索，否则存的是真正的孩子
              var lc = lt[k] === 1 ? (lref[k] || null) : (nd.l || null);
              var rc = rt[k] === 1 ? (rref[k] || null) : (nd.r || null);
              blocks.push(D.blk(k, ADDR12[k] * 1 + 0x40, [
                D.cell('ltag', String(lt[k] || 0), { state: st }),
                D.cell('lchild', lc ? D.hex(ADDR12[lc] + 0x40) : 'NULL', {
                  ref: lc, state: st
                }),
                D.cell('data', nd.d, { state: st }),
                D.cell('rchild', rc ? D.hex(ADDR12[rc] + 0x40) : 'NULL', {
                  ref: rc, state: st
                }),
                D.cell('rtag', String(rt[k] || 0), { state: st })
              ], { state: st, tag: '结点 ' + nd.d }));
              nodes.push({ id: k, label: nd.d, sub: D.hex(ADDR12[k] + 0x40), state: st });
            });
            ORDER.forEach(function (k) {
              var nd = TREE[k];
              if (nd.l) edges.push({ from: k, to: nd.l, kind: 'lchild' });
              if (nd.r) edges.push({ from: k, to: nd.r, kind: 'rchild' });
            });
            // 线索边
            ORDER.forEach(function (k) {
              if (lt[k] === 1 && lref[k]) edges.push({ from: k, to: lref[k], kind: 'thread' });
              if (rt[k] === 1 && rref[k]) edges.push({ from: k, to: rref[k], kind: 'thread' });
            });
            return {
              blocks: blocks,
              vars: [D.v('T', D.hex(ADDR12.A + 0x40), { type: 'BiThrTree', ref: 'A', addr: 0x7FFC00 })],
              logic: {
                kind: 'tree', nodes: nodes, edges: edges, root: 'A',
                marks: opt.marks || [],
                caption: opt.caption || '逻辑结构：线索二叉树（虚线 = 线索，不是孩子）'
              }
            };
          }

          function S(o) {
            if (o.states) for (var k in o.states) states[k] = o.states[k];
            var sc = scene(o);
            out.push(D.snap({
              blocks: sc.blocks, vars: sc.vars, logic: sc.logic,
              lines: o.lines, note: o.note,
              stats: o.stats || []
            }));
          }

          S({
            lines: TH.L('} BiThrNode, *BiThrTree;'),
            note: '线索二叉树的结点有 <b>5 个域</b> = 20 字节：lchild、data、rchild、ltag、rtag。' +
              '现在 tag 全是 0，表示两个指针域都指向<b>真正的孩子</b>。' +
              '这棵树 6 个结点共 12 个指针域，其中 <b>7 个是 NULL</b>——正好是 n+1。',
            stats: [D.stat('结点数', 6), D.stat('指针域', 12), D.stat('空指针域', 7),
            D.stat('每结点', '20 B')]
          });

          // 中序线索化：按中序序列逐个处理
          for (var idx = 0; idx < IN.length; idx++) {
            var k = IN[idx];
            var p = pred[k], s2 = succ[k];
            var stMap = {}; stMap[k] = 'active';
            if (p) stMap[p] = 'done';
            var changes = [];
            if (!TREE[k].l) {
              lt[k] = 1; lref[k] = p;
              changes.push('左孩子为空 → <code>ltag=1</code>，<code>lchild</code> 改为指向<b>前驱 ' +
                (p ? p : 'NULL') + '</b>');
            }
            if (!TREE[k].r) {
              rt[k] = 1; rref[k] = s2;
              changes.push('右孩子为空 → <code>rtag=1</code>，<code>rchild</code> 改为指向<b>后继 ' +
                (s2 ? s2 : 'NULL') + '</b>');
            }
            for (var q in states) states[q] = states[q] === 'active' ? 'done' : states[q];
            S({
              states: stMap,
              lines: TH.L('if (!p->lchild) {', 'if (pre && !pre->rchild) {'),
              note: '按中序序列处理第 ' + (idx + 1) + ' 个结点 <code>' + TREE[k].d + '</code>：' +
                (changes.length ? changes.join('；') + '。' :
                  '它的左右孩子都有，两个指针域都是"真指针"，不需要线索化。') +
                ' 注意：<b>只有空指针域才会被复用</b>，非空的绝不动。',
              opt: { marks: [{ id: k, text: 'pre/cur', side: 'bottom' }] },
              stats: [D.stat('中序序列', IN.slice(0, idx + 1).join(' ') + ' …'),
              D.stat('已用空域', Object.keys(lt).filter(function (x) { return lt[x]; }).length +
                Object.keys(rt).filter(function (x) { return rt[x]; }).length)]
            });
          }

          for (var q2 in states) states[q2] = 'normal';
          S({
            lines: TH.L('// 线索化之后'),
            note: '线索化完成。<b>7 个原本浪费的空指针域全部被利用起来</b>，' +
              '虚线就是线索：它们让"求前驱/后继"变成一次指针跳转。' +
              '看存储视图：<code>ltag / rtag = 1</code> 的格子里，指针域存的是<b>线索</b>而不是孩子，' +
              '所以必须先读 tag 才知道该怎么解释这个指针——这是唯一的代价。',
            stats: [D.stat('结点数', 6), D.stat('线索数', 7), D.stat('空域浪费', '0')]
          });

          // 沿线遍历
          var cur = IN[0], seqv = [];
          while (cur) {
            seqv.push(cur);
            for (var q3 in states) states[q3] = 'done';
            states[cur] = 'active';
            S({
              lines: TH.L('// 顺着 rchild 线索'),
              note: '沿右线索走：<code>' + TREE[cur].d + '</code>' +
                (succ[cur] ? ' → <code>' + succ[cur] + '</code>' : ' 是最后一个结点') + '。' +
                '整个过程<b>一个栈都没用</b>，空间 O(1)——这就是线索二叉树存在的理由。' +
                '访问序列：<code>' + seqv.join(' ') + '</code>。',
              opt: { marks: [{ id: cur, text: 'p', side: 'bottom' }] },
              stats: [D.stat('访问序列', seqv.join(' ')), D.stat('辅助空间', 'O(1)')]
            });
            cur = succ[cur];
          }
          S({
            lines: [],
            note: '<b>折中总结</b>：线索二叉树用 <b>2 个 tag 域（8 字节/结点）</b>' +
              '换来了 O(1) 空间的遍历能力。' +
              '如果树不需要频繁遍历，这 8 字节就是纯浪费；如果需要，它就是关键优化。',
            stats: [D.stat('中序序列', IN.join(' ')), D.stat('遍历空间', 'O(1)'),
            D.stat('额外代价', '+8 B/结点')]
          });
          return out;
        }
      }
    ]
  });

})();
