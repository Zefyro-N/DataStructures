/* ============================================================
 * modules/graph.js —— 第 7 章 图
 *   ① 邻接矩阵 AMGraph  顶点表 + n×n 矩阵，空间 O(n²)
 *   ② 邻接表   ALGraph  顶点表 + 边结点链表，空间 O(n+e)
 * 同一个无向图，两种存储结构，同样的 DFS 走法。
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  var V = ['A', 'B', 'C', 'D', 'E'];
  var N = V.length;
  // 无向边：AB AC BD BE CD DE
  var EDGES = [['A', 'B'], ['A', 'C'], ['B', 'D'], ['B', 'E'], ['C', 'D'], ['D', 'E']];

  function idxOf(v) { return V.indexOf(v); }
  function adj(v) {                                  // 邻接点（按顶点序号升序）
    var out = [];
    EDGES.forEach(function (e) {
      if (e[0] === v) out.push(e[1]);
      if (e[1] === v) out.push(e[0]);
    });
    return out.sort(function (a, b) { return idxOf(a) - idxOf(b); });
  }
  function hasEdge(a, b) {
    return EDGES.some(function (e) { return (e[0] === a && e[1] === b) || (e[0] === b && e[1] === a); });
  }

  function graphLogic(states, opt) {
    opt = opt || {};
    var nodes = V.map(function (v) {
      return { id: 'v' + v, label: v, state: (states && states[v]) || 'normal' };
    });
    var edges = EDGES.map(function (e) {
      var act = opt.activeEdge && ((opt.activeEdge[0] === e[0] && opt.activeEdge[1] === e[1]) ||
        (opt.activeEdge[0] === e[1] && opt.activeEdge[1] === e[0]));
      return {
        from: 'v' + e[0], to: 'v' + e[1], kind: 'graph',
        directed: false, state: act ? 'active' : 'normal'
      };
    });
    return {
      kind: 'graph', nodes: nodes, edges: edges,
      caption: opt.caption || ('逻辑结构：无向图 G，' + N + ' 个顶点、' + EDGES.length + ' 条边')
    };
  }

  /* =========================================================
   * ① 邻接矩阵
   * ========================================================= */
  var VEX_BASE = 0x1000;
  var ARC_BASE = VEX_BASE + N * 4;          // vexs 紧接着就是 arcs，同属一个结构体
  var VN_BASE = ARC_BASE + N * N * 4;

  var MG_CODE = [
    '#define MVNum 100',
    'typedef struct {',
    '    VerTexType vexs[MVNum];        // 顶点表：存顶点本身',
    '    ArcType    arcs[MVNum][MVNum]; // arcs[i][j]=1 表示有边',
    '    int        vexnum, arcnum;     // 顶点数、边数',
    '} AMGraph;',
    '',
    '// 空间复杂度 O(n²)：n = 100 时，即使只有 3 条边也要占 10000 个单元',
    '// 无向图的邻接矩阵沿主对角线对称 -> 可以只存上三角，再省一半',
    '',
    '// 深度优先搜索（DFS）',
    'void DFS(AMGraph G, int v) {',
    '    visit(v);  visited[v] = true;',
    '    for (int w = 0; w < G.vexnum; w++)      // 扫描第 v 行',
    '        if (G.arcs[v][w] && !visited[w])',
    '            DFS(G, w);                     // 递归深入',
    '}',
    '',
    '// 广度优先搜索（BFS）',
    'void BFS(AMGraph G, int v) {',
    '    InitQueue(Q);  visit(v);  visited[v] = true;  EnQueue(Q, v);',
    '    while (!QueueEmpty(Q)) {',
    '        DeQueue(Q, u);',
    '        for (int w = 0; w < G.vexnum; w++)',
    '            if (G.arcs[u][w] && !visited[w]) {',
    '                visit(w);  visited[w] = true;  EnQueue(Q, w);',
    '            }',
    '    }',
    '}'
  ].join('\n');
  var MG = D.code(MG_CODE);

  function mgScene(states, opt) {
    opt = opt || {};
    states = states || {};
    var blocks = [];
    // 顶点表
    var vcells = V.map(function (v, i) {
      return D.cell('elem', v, {
        id: 'vex' + i, addr: VEX_BASE + i * 4,
        state: states[v] || 'normal'
      });
    });
    blocks.push(D.blk('vexs', VEX_BASE, vcells, {
      role: 'arr', cols: N, perCellAddr: true,
      tag: 'vexs[0..' + (N - 1) + '] 顶点表（' + (N * 4) + ' 字节）'
    }));
    // 邻接矩阵：一行一个块，地址连续
    for (var i = 0; i < N; i++) {
      var cells = [];
      for (var j = 0; j < N; j++) {
        var on = hasEdge(V[i], V[j]);
        var st = 'normal';
        if (opt.row === i) st = 'mate';
        if (opt.row === i && opt.col === j) st = 'active';
        cells.push(D.cell('elem', on ? '1' : '0', {
          id: 'arc' + i + '_' + j, addr: ARC_BASE + (i * N + j) * 4,
          state: st
        }));
      }
      blocks.push(D.blk('arcrow' + i, ARC_BASE + i * N * 4, cells, {
        role: 'arr', cols: N, perCellAddr: true,
        tag: 'arcs[' + i + '][0..' + (N - 1) + ']  ← ' + V[i] + ' 的行'
      }));
    }
    blocks.push(D.blk('meta', VN_BASE, [
      D.cell('idx', String(N), {}), D.cell('idx', String(EDGES.length), {})
    ], { role: 'arr', cols: 2, perCellAddr: true, tag: 'vexnum=5, arcnum=6' }));

    return {
      blocks: blocks,
      vars: [D.v('G', D.hex(VEX_BASE), { type: 'AMGraph', addr: 0x7FFC00 }),
        D.v('visited[5]', opt.visitedStr || '0 0 0 0 0', { type: 'bool[5]', addr: 0x7FFC40 })]
    };
  }

  function visitStr(visited) {
    return V.map(function (v) { return visited[v] ? '1' : '0'; }).join(' ');
  }

  var mgraph = D.register({
    id: 'mgraph', group: '图', title: '邻接矩阵 AMGraph', tag: '顺序存储',
    desc: '邻接矩阵把图存成一个 <b>n×n 的二维数组</b>：<code>arcs[i][j]=1</code> 表示 i、j 之间有边。' +
      '判断两点是否相邻是 <b>O(1)</b>，而且它本来就是二维数组，在内存里还是一段连续空间。' +
      '代价是空间 <b>O(n²)</b>——稀疏图上大片的全是 0。',
    code: MG_CODE,
    ops: [
      {
        label: '深度优先搜索 DFS',
        run: function () { return dfsMatrix('dfs'); }
      },
      {
        label: '广度优先搜索 BFS',
        run: function () { return dfsMatrix('bfs'); }
      }
    ]
  });

  function dfsMatrix(kind) {
    var out = [];
    var visited = {}, seq = [], stack = [];
    var doneEdges = [];

    function S(o) {
      var sc = mgScene(o.states || {}, o.opt || {});
      out.push(D.snap({
        blocks: sc.blocks, vars: sc.vars,
        logic: graphLogic(o.states || {}, o.opt || {}),
        lines: MG.L(kind === 'dfs' ? 'if (G.arcs[v][w] && !visited[w])' : 'while (!QueueEmpty(Q))'),
        note: o.note,
        stats: o.stats || [
          D.stat('访问序列', seq.join(' ') || '—'),
          D.stat('visited', visitStr(visited))
        ]
      }));
    }

    S({
      note: '邻接矩阵的资源：顶点表 <code>vexs[5]</code>（20 字节）+ 矩阵 <code>arcs[5][5]</code>（100 字节）' +
        '+ 两个计数，合起来 <b>5×5×4 + 5×4 + 8 = 128 字节</b>，全部连在一块。' +
        '注意矩阵的 0 也实实在在占着内存——这就是 O(n²) 的含义。',
      stats: [D.stat('顶点数', N), D.stat('边数', EDGES.length),
      D.stat('矩阵单元', N * N), D.stat('其中为 0', N * N - EDGES.length * 2)]
    });

    if (kind === 'dfs') {
      var depth = 0;
      function dfs(v) {
        visited[v] = true; seq.push(v); depth++;
        var st = {}; V.forEach(function (x) { if (visited[x]) st[x] = 'done'; }); st[v] = 'active';
        S({
          states: st,
          note: '<b>DFS 访问 <code>' + v + '</code></b>（递归深度 ' + depth +
            '）。<code>visited[' + idxOf(v) + '] = true</code>，然后扫描第 ' +
            idxOf(v) + ' 行找下一个未访问的邻接点。',
          opt: { row: idxOf(v), caption: '逻辑结构：无向图 G（DFS 访问顺序 ' + seq.join('→') + '）' },
          stats: [D.stat('访问序列', seq.join(' ')), D.stat('递归深度', depth),
          D.stat('扫描行', idxOf(v))]
        });
        adj(v).forEach(function (w) {
          if (visited[w]) return;
          S({
            states: (function () { var s = {}; V.forEach(function (x) { if (visited[x]) s[x] = 'done'; }); return s; })(),
            note: '第 ' + idxOf(v) + ' 行的第 ' + idxOf(w) + ' 列 <code>arcs[' + idxOf(v) + '][' +
              idxOf(w) + '] = 1</code>，且 <code>visited[' + idxOf(w) + '] = 0</code>' +
              ' → 递归进入 <code>' + w + '</code>。',
            opt: {
              row: idxOf(v), col: idxOf(w), activeEdge: [v, w],
              caption: '逻辑结构：无向图 G（DFS 访问顺序 ' + seq.join('→') + '）'
            },
            stats: [D.stat('访问序列', seq.join(' ')), D.stat('检查边', v + '–' + w)]
          });
          dfs(w);
        });
        depth--;
      }
      dfs(V[0]);
    } else {
      var q = [V[0]];
      visited[V[0]] = true;
      S({
        states: (function () { var s = {}; s[V[0]] = 'active'; return s; })(),
        note: 'BFS 用<b>队列</b>：先把起点 <code>' + V[0] + '</code> 入队并标记已访问。' +
          '队空时结束，所以不会像 DFS 那样需要递归栈。',
        opt: { row: 0, caption: '逻辑结构：无向图 G（BFS）' },
        stats: [D.stat('队列', q.join(' ')), D.stat('访问序列', '—')]
      });
      while (q.length) {
        var v = q.shift();
        seq.push(v);
        var st2 = {}; V.forEach(function (x) { if (visited[x]) st2[x] = 'done'; }); st2[v] = 'active';
        S({
          states: st2,
          note: '<b>出队并访问 <code>' + v + '</code></b>，扫描它的第 ' + idxOf(v) +
            ' 行，把所有"有边且未访问"的邻接点全部入队。' +
            '这是 BFS 与 DFS 的唯一区别：DFS 立刻递归深入，BFS 先排队。',
          opt: { row: idxOf(v), caption: '逻辑结构：无向图 G（BFS 访问顺序 ' + seq.join('→') + '）' },
          stats: [D.stat('访问序列', seq.join(' ')), D.stat('队列', q.join(' ') || '空')]
        });
        adj(v).forEach(function (w) {
          if (visited[w]) return;
          visited[w] = true;
          q.push(w);
          S({
            states: (function () { var s = {}; V.forEach(function (x) { if (visited[x]) s[x] = 'done'; }); return s; })(),
            note: '<code>arcs[' + idxOf(v) + '][' + idxOf(w) + '] = 1</code> 且未访问 → ' +
              '<code>' + w + '</code> 入队。队列变成 <code>' + q.join(' ') + '</code>。',
            opt: {
              row: idxOf(v), col: idxOf(w), activeEdge: [v, w],
              caption: '逻辑结构：无向图 G（BFS 访问顺序 ' + seq.join('→') + '）'
            },
            stats: [D.stat('访问序列', seq.join(' ')), D.stat('队列', q.join(' '))]
          });
        });
      }
    }

    var stAll = {}; V.forEach(function (x) { stAll[x] = 'done'; });
    S({
      states: stAll,
      note: '遍历完成，顺序为 <code>' + seq.join(' → ') + '</code>。' +
        '<b>邻接矩阵的代价</b>：无论访问谁，都要把整行 5 个单元扫一遍，' +
        '所以总时间是 O(n²)；而邻接表只扫真正存在的边，是 O(n+e)。',
      opt: { caption: '逻辑结构：无向图 G（' + (kind === 'dfs' ? 'DFS' : 'BFS') +
        ' 完成：' + seq.join(' → ') + '）' },
      stats: [D.stat('访问序列', seq.join(' ')), D.stat('时间', 'O(n²)'),
      D.stat('空间', 'O(n²)')]
    });
    return out;
  }

  /* =========================================================
   * ② 邻接表
   * ========================================================= */
  var AL_VEX_BASE = 0x2000;
  var AL_META = AL_VEX_BASE + N * 8;
  var edgePool = D.pool({ align: 20, start: 0x2800, count: 40, seed: 67 });

  // 每条边两个方向的边结点，预先固定地址，保证多次演示一致
  var EDGENODES = {};   // key "A->B" => {id, addr, adj}
  V.forEach(function (v) {
    adj(v).forEach(function (w) {
      EDGENODES[v + '>' + w] = {
        id: 'e' + v + w,
        addr: edgePool.alloc(),
        adj: idxOf(w)
      };
    });
  });

  var AL_CODE = [
    'typedef struct ArcNode {                       // 边结点',
    '    int             adjvex;    // 该边指向的顶点在顶点表中的下标',
    '    struct ArcNode *nextarc;   // 指向下一条边',
    '    InfoType        info;      // 权值等附加信息（可选）',
    '} ArcNode;                              // 8 字节（不含 info）',
    '',
    'typedef struct VNode {                         // 顶点结点',
    '    VerTexType      data;      // 顶点信息',
    '    ArcNode        *firstarc;  // 指向第一条依附该顶点的边',
    '} VNode, AdjList[MVNum];',
    '',
    'typedef struct {',
    '    AdjList vertices;          // 顶点表',
    '    int     vexnum, arcnum;',
    '} ALGraph;',
    '',
    '// 空间 O(n + e)：无向图有 2e 个边结点，有向图 e 个',
    '// 代价：判断两个顶点之间是否有边，必须遍历其中一条链，最坏 O(n)',
    '',
    'void DFS_AL(ALGraph G, int v) {',
    '    visit(v); visited[v] = true;',
    '    ArcNode *p = G.vertices[v].firstarc;   // 顺着边链走',
    '    while (p) {',
    '        if (!visited[p->adjvex]) DFS_AL(G, p->adjvex);',
    '        p = p->nextarc;',
    '    }',
    '}'
  ].join('\n');
  var AL = D.code(AL_CODE);

  function alScene(states, opt) {
    opt = opt || {};
    states = states || {};
    var blocks = [], rows = [];

    V.forEach(function (v, i) {
      var chain = adj(v).map(function (w) {
        var en = EDGENODES[v + '>' + w];
        return { id: en.id, adj: en.adj, state: (opt.activeChain === v) ? 'active' : 'normal' };
      });
      var first = chain.length ? EDGENODES[v + '>' + V[chain[0].adj]] : null;
      blocks.push(D.blk('va' + i, AL_VEX_BASE + i * 8, [
        D.cell('elem', v, { state: states[v] || 'normal' }),
        D.cell('firstarc', first ? D.hex(first.addr) : 'NULL', {
          ref: chain.length ? chain[0].id : null, state: states[v] || 'normal'
        })
      ], {
        state: states[v] || 'normal', perCellAddr: true,
        tag: 'vertices[' + i + '] = ' + v
      }));
      rows.push({
        id: 'va' + i, label: v, state: states[v] || 'normal', chain: chain
      });
    });

    // 边结点块（地址分散）
    var done = {};
    V.forEach(function (v) {
      var ch = adj(v);
      ch.forEach(function (w, k) {
        var en = EDGENODES[v + '>' + w];
        if (done[en.id]) return;
        done[en.id] = 1;
        var nx = (k + 1 < ch.length) ? EDGENODES[v + '>' + ch[k + 1]] : null;
        var active = (opt.activeChain === v);
        blocks.push(D.blk(en.id, en.addr, [
          D.cell('adjvex', String(en.adj), {
            state: active ? 'active' : 'normal',
            ref: active ? ('va' + en.adj) : null
          }),
          D.cell('nextarc', nx ? D.hex(nx.addr) : 'NULL', {
            ref: nx ? nx.id : null, state: active ? 'active' : 'normal'
          })
        ], {
          state: active ? 'active' : 'normal',
          tag: '边 ' + v + '→' + V[en.adj]
        }));
      });
    });

    blocks.push(D.blk('almeta', AL_META, [
      D.cell('idx', String(N), {}), D.cell('idx', String(EDGES.length), {})
    ], { role: 'arr', cols: 2, perCellAddr: true, tag: 'vexnum=5, arcnum=6' }));

    return {
      blocks: blocks,
      vars: (function () {
        var arr = [D.v('G', D.hex(AL_VEX_BASE), { type: 'ALGraph', addr: 0x7FFC00 })];
        if (opt.p) arr.push(D.v('p', D.hex(opt.p), {
          type: 'ArcNode *', addr: 0x7FFC04, ref: opt.pRef || null, state: 'active'
        }));
        return arr;
      })(),
      logic: {
        kind: 'adjlist', adj: rows,
        caption: opt.caption || ('逻辑结构：无向图 G 的邻接表——顶点表 + ' +
          (EDGES.length * 2) + ' 个边结点（每条无向边存两次）')
      }
    };
  }

  var algraph = D.register({
    id: 'algraph', group: '图', title: '邻接表 ALGraph', tag: '链式存储',
    desc: '邻接表 = <b>顶点数组 + 边结点链表</b>。顶点表是顺序存储（地址连续），' +
      '而每个边结点是 <code>new</code> 出来的，地址分散在堆里，靠 <code>nextarc</code> 串起来。' +
      '空间 <b>O(n+e)</b>，稀疏图上远优于邻接矩阵；代价是判断「两点是否相邻」要顺着链找。',
    code: AL_CODE,
    ops: [
      {
        label: '看存储布局（顶点表 + 边链）',
        run: function () {
          var out = [];
          function S(o) {
            var sc = alScene(o.states || {}, o.opt || {});
            out.push(D.snap({
              blocks: sc.blocks, vars: sc.vars,
              logic: graphLogic(o.states || {}, o.opt || {}),
              lines: o.lines, note: o.note, stats: o.stats || []
            }));
          }
          var i, eNodes = EDGES.length * 2;
          var nodeBytes = 0;
          V.forEach(function (v) { nodeBytes += adj(v).length; });
          S({
            lines: AL.L('} ALGraph;'),
            note: '<b>顶点表是连续的</b>：<code>vertices[0..4]</code> 各 8 字节（data + firstarc），' +
              '地址 <code>' + D.hex(AL_VEX_BASE) + ' – ' + D.hex(AL_VEX_BASE + N * 8 - 1) + '</code>。',
            stats: [D.stat('顶点表', N * 8 + ' B'), D.stat('边结点', eNodes + ' 个'),
            D.stat('空间', 'O(n+e)')]
          });
          for (i = 0; i < N; i++) {
            var st = {}; st[V[i]] = 'active';
            S({
              states: st,
              opt: { activeChain: V[i], caption: '逻辑结构：无向图 G 的邻接表' },
              lines: AL.L('void DFS_AL(ALGraph G, int v) {'),
              note: '顶点 <code>' + V[i] + '</code> 的 <code>firstarc</code> 指向它的第一条边结点，' +
                '那条边结点又在堆里的地址 <code>' +
                D.hex(EDGENODES[V[i] + '>' + adj(V[i])[0]].addr) + '</code>。' +
                '注意 <code>adjvex</code> 里存的是<b>顶点下标</b>（' +
                adj(V[i]).map(function (w) { return idxOf(w); }).join(', ') +
                '），不是地址——这是邻接表最容易混淆的地方。',
              stats: [D.stat('顶点', V[i]), D.stat('出边数', adj(V[i]).length),
              D.stat('边链', adj(V[i]).join(' → '))]
            });
          }
          S({
            lines: AL.L('// 空间 O(n + e)'),
            note: '<b>与邻接矩阵对比</b>：矩阵要 100 个单元，邻接表只要 ' + N +
              ' 个顶点 + ' + eNodes + ' 个边结点 = <b>' + (N + eNodes) + '</b> 个单元。' +
              '图越稀疏，差距越大。代价：<code>arcs[i][j]</code> 那种 O(1) 的邻接判断没有了，' +
              '现在必须遍历 <code>' + V[1] + '</code> 的边链（' + adj(V[1]).length + ' 步）。' +
              '所以稠密图用矩阵、稀疏图用邻接表，这是教材里那条经验法则的由来。',
            opt: { caption: '逻辑结构：无向图 G' },
            stats: [D.stat('矩阵方案', N * N + ' 单元'), D.stat('邻接表方案', (N + eNodes) + ' 单元'),
            D.stat('判断邻接', 'O(n)')]
          });
          return out;
        }
      },
      {
        label: '深度优先搜索 DFS',
        run: function () {
          var out = [], visited = {}, seq = [];
          var lines = AL.L('void DFS_AL(ALGraph G, int v) {');
          function S(o) {
            var sc = alScene(o.states || {}, o.opt || {});
            out.push(D.snap({
              blocks: sc.blocks, vars: sc.vars,
              logic: graphLogic(o.states || {}, o.opt || {}),
              lines: o.lines || lines, note: o.note,
              stats: o.stats || [
                D.stat('访问序列', seq.join(' ') || '—'),
                D.stat('visited', visitStr(visited))
              ]
            }));
          }
          function dfs(v) {
            visited[v] = true; seq.push(v);
            var st = {}; V.forEach(function (x) { if (visited[x]) st[x] = 'done'; }); st[v] = 'active';
            S({
              states: st,
              opt: { activeChain: v, caption: '逻辑结构：无向图 G（DFS：' + seq.join('→') + '）' },
              note: '<b>访问 <code>' + v + '</code></b>，然后顺着 <code>vertices[' + idxOf(v) +
                '].firstarc</code> 走它的边链：' + adj(v).join(' → ') + '。',
              stats: [D.stat('访问序列', seq.join(' ')), D.stat('边链长度', adj(v).length)]
            });
            adj(v).forEach(function (w) {
              if (visited[w]) {
                S({
                  states: (function () { var s = {}; V.forEach(function (x) { if (visited[x]) s[x] = 'done'; }); return s; })(),
                  opt: { activeChain: v, caption: '逻辑结构：无向图 G（DFS：' + seq.join('→') + '）' },
                  note: '边链上的 <code>adjvex = ' + idxOf(w) + '</code> 对应顶点 <code>' + w +
                    '</code>，但 <code>' + w + '</code> 已访问过，跳过，<code>p = p->nextarc</code>。',
                  stats: [D.stat('访问序列', seq.join(' ')), D.stat('跳过', w)]
                });
                return;
              }
              S({
                states: (function () { var s = {}; V.forEach(function (x) { if (visited[x]) s[x] = 'done'; }); return s; })(),
                opt: { activeChain: v, caption: '逻辑结构：无向图 G（DFS：' + seq.join('→') + '）' },
                note: '边链上的 <code>adjvex = ' + idxOf(w) + '</code> 对应顶点 <code>' + w +
                  '</code>，未访问 → <code>DFS_AL(G, ' + idxOf(w) + ')</code> 递归深入。' +
                  '注意这里<b>不需要扫描整行</b>，只走真实存在的边。',
                stats: [D.stat('访问序列', seq.join(' ')), D.stat('进入', w)]
              });
              dfs(w);
            });
          }
          S({
            note: '邻接表上的 DFS。顶点表是连续的，但每走一步都要跳到堆里那个分散的边结点，' +
              '再读到它的 <code>adjvex</code> 才能知道通向哪个顶点。',
            stats: [D.stat('访问序列', '—'), D.stat('空间', 'O(n+e)')]
          });
          dfs(V[0]);
          S({
            states: (function () { var s = {}; V.forEach(function (x) { s[x] = 'done'; }); return s; })(),
            note: 'DFS 完成：<code>' + seq.join(' → ') + '</code>，与邻接矩阵版本的顺序<b>完全一致</b>。' +
              '可见遍历顺序由<b>算法</b>决定，存储结构只影响时间和空间代价。',
            stats: [D.stat('访问序列', seq.join(' ')), D.stat('时间', 'O(n+e)'),
            D.stat('空间', 'O(n+e)')]
          });
          return out;
        }
      }
    ]
  });

})();
