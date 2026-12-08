/* ============================================================
 * modules/array.js —— 第 5 章 数组和广义表（存储部分）
 *   ① 二维数组        行主序映射：a[i][j] 到底落在哪个字节
 *   ② 对称矩阵压缩     只存下三角，k = i(i-1)/2 + j-1
 *   ③ 稀疏矩阵三元组   只存非零元 (i, j, e)
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  /* =========================================================
   * ① 二维数组的行主序映射
   * ========================================================= */
  var M = 3, N = 4;
  var A_BASE = 0x1000;

  var ARR_CODE = [
    '#define M 3',
    '#define N 4',
    '',
    'int a[M][N];      // C 语言中二维数组按"行主序"连续存放',
    '',
    '// 元素 a[i][j] 的地址（0 ≤ i < M，0 ≤ j < N）',
    '// LOC(a[i][j]) = LOC(a[0][0]) + (i * N + j) * sizeof(int)',
    '//                        ↑ 前面完整放满了 i 行，再加本行的 j 个',
    '',
    'for (int i = 0; i < M; i++)',
    '    for (int j = 0; j < N; j++)',
    '        visit(a[i][j]);        // 按行遍历 = 按地址递增遍历',
    '',
    '// 若按列优先（如 FORTRAN）则相反：',
    '// LOC(a[i][j]) = LOC(a[0][0]) + (j * M + i) * L'
  ].join('\n');
  var AR = D.code(ARR_CODE);

  function matVal(i, j) { return String(i * N + j); }

  function mat2dScene(opt) {
    opt = opt || {};
    var cells = [], rowLabs = [], colLabs = [];
    for (var j = 0; j < N; j++) colLabs.push('j=' + j);
    for (var i = 0; i < M; i++) {
      rowLabs.push('i=' + i);
      for (var jj = 0; jj < N; jj++) {
        var st = 'normal';
        if (opt.hl && opt.hl[0] === i && opt.hl[1] === jj) st = 'active';
        else if (opt.hlRow === i) st = 'mate';
        else if (opt.done && opt.done[i * N + jj]) st = 'done';
        cells.push({ v: matVal(i, jj), state: st, sub: String(i * N + jj) });
      }
    }
    // 存储视图：每一行一个块，地址连续，整块 12×4 = 48 字节
    var blocks = [];
    for (var r = 0; r < M; r++) {
      var bcells = [];
      for (var c = 0; c < N; c++) {
        var k = r * N + c;
        var stt = 'normal';
        if (opt.hl && opt.hl[0] === r && opt.hl[1] === c) stt = 'active';
        else if (opt.hlRow === r) stt = 'mate';
        else if (opt.done && opt.done[k]) stt = 'dim';
        bcells.push(D.cell('elem', matVal(r, c), {
          id: 'a' + k, addr: A_BASE + k * 4, state: stt
        }));
      }
      blocks.push(D.blk('row' + r, A_BASE + r * N * 4, bcells, {
        role: 'arr', cols: N, perCellAddr: true,
        tag: '第 ' + r + ' 行（a[' + r + '][0…' + (N - 1) + ']）'
      }));
    }
    return {
      blocks: blocks,
      logic: {
        kind: 'grid', cols: N, cells: cells,
        rowLabels: rowLabs, colLabels: colLabs,
        caption: '逻辑结构：二维数组 a[' + M + '][' + N + ']，' +
          '共 ' + (M * N) + ' 个元素；格子右下角小数字是它在内存中的线性下标'
      }
    };
  }

  var matrix2d = D.register({
    id: 'matrix2d', group: '数组与矩阵', title: '二维数组（行主序）', tag: '顺序存储',
    desc: '二维数组在内存里其实是<b>一维连续</b>的：C 语言按<b>行主序</b>存放，' +
      '<code>a[i][j]</code> 的地址 = 基址 + <code>(i×N + j)×4</code>。' +
      '因为映射公式是线性的，所以二维数组可以「随机存取」；' +
      '也因为按行遍历恰好顺着地址递增，它比按列遍历<b>缓存更友好</b>。',
    code: ARR_CODE,
    ops: [
      {
        label: '定位 a[i][j] 的存储位置',
        params: [D.param('i', 'i', 1, { type: 'number', min: 0, max: M - 1, width: 40 }),
          D.param('j', 'j', 2, { type: 'number', min: 0, max: N - 1, width: 40 })],
        run: function (p) {
          var i = parseInt(p.i, 10); if (isNaN(i)) i = 1;
          var j = parseInt(p.j, 10); if (isNaN(j)) j = 2;
          i = Math.max(0, Math.min(M - 1, i));
          j = Math.max(0, Math.min(N - 1, j));
          var out = [];
          function S(o) {
            var sc = mat2dScene(o);
            out.push(D.snap({
              blocks: sc.blocks, logic: sc.logic, lines: o.lines, note: o.note,
              vars: o.vars || [], stats: o.stats || []
            }));
          }
          var k = i * N + j;
          var addr = A_BASE + k * 4;

          S({
            lines: AR.L('int a[M][N];'),
            note: '数组 <code>a[' + M + '][' + N + ']</code> 占 <b>' + (M * N * 4) +
              ' 字节</b>，全部在地址 <code>' + D.hex(A_BASE) + ' – ' +
              D.hex(A_BASE + M * N * 4 - 1) + '</code> 这一段连续空间里。' +
              '逻辑视图的二维网格只是<b>人脑中的组织方式</b>。',
            stats: [D.stat('元素个数', M * N), D.stat('总字节', M * N * 4)]
          });

          S({
            hl: [i, j],
            lines: AR.L('LOC(a[i][j])'),
            note: '要找 <code>a[' + i + '][' + j + ']</code>。先数它前面有多少个元素：' +
              '完整的长 ' + i + ' 行（每行 ' + N + ' 个）+ 本行前 ' + j + ' 个 = ' +
              '<code>' + i + '×' + N + ' + ' + j + ' = ' + k + '</code>。',
            vars: [D.v('i', i, { type: 'int', addr: 0x7FFC00 }), D.v('j', j, { type: 'int', addr: 0x7FFC04 })],
            stats: [D.stat('线性下标 k', k), D.stat('前面有', k + ' 个元素')]
          });

          S({
            hl: [i, j],
            lines: AR.L('LOC(a[i][j])'),
            note: '再乘元素大小得到偏移，加上基址：<code>' +
              D.hex(A_BASE) + ' + ' + k + '×4 = ' + D.hex(addr) + '</code>。' +
              '看存储视图：高亮的那一格，地址正是 <code>' + D.hex(addr) + '</code>。',
            vars: [D.v('i', i, { type: 'int', addr: 0x7FFC00 }), D.v('j', j, { type: 'int', addr: 0x7FFC04 })],
            stats: [D.stat('线性下标 k', k), D.stat('地址', D.hex(addr))]
          });

          S({
            hl: [i, j],
            lines: AR.L('// LOC(a[i][j]) = LOC(a[0][0]) + (i * N + j)'),
            note: '<b>关键</b>：这个公式里没有任何"查找"动作，全是乘加运算，所以是 <b>O(1) 随机存取</b>。' +
              '对比一下链表——链表想取第 k 个元素必须从头走 k 步。' +
              '这就是"顺序存储"换来的最大好处，而代价是插入删除要搬家、容量固定。',
            stats: [D.stat('时间复杂度', 'O(1)'), D.stat('地址', D.hex(addr))]
          });
          return out;
        }
      },
      {
        label: '按行遍历全部元素',
        run: function () {
          var out = [], done = {};
          function S(o) {
            var sc = mat2dScene(o);
            out.push(D.snap({
              blocks: sc.blocks, logic: sc.logic, lines: o.lines, note: o.note,
              vars: o.vars || [], stats: o.stats || []
            }));
          }
          S({
            lines: AR.L('for (int i = 0; i < M; i++)'),
            note: '按行优先遍历：外层循环 i 走行，内层循环 j 走列。注意观察存储视图里高亮块的<b>跳动方向</b>。',
            stats: [D.stat('已访问', 0), D.stat('地址是否递增', '—')]
          });
          var lastAddr = null, mono = true;
          for (var i = 0; i < M; i++) {
            for (var j = 0; j < N; j++) {
              var k = i * N + j;
              var addr = A_BASE + k * 4;
              if (lastAddr != null && addr <= lastAddr) mono = false;
              lastAddr = addr;
              done[k] = true;
              S({
                hl: [i, j], done: done,
                lines: AR.L('visit(a[i][j]);'),
                note: '访问 <code>a[' + i + '][' + j + ']</code> → 线性下标 <b>' + k +
                  '</b> → 地址 <code>' + D.hex(addr) + '</code>。' +
                  (j === 0 && i > 0 ? '换行了，但地址只是<b>接着往下</b>，因为上一行的末尾和这一行的开头是相邻的。' : ''),
                stats: [D.stat('已访问', k + 1), D.stat('地址递增', mono ? '是' : '否')]
              });
            }
          }
          S({
            lines: AR.L('// 若按列优先'),
            note: '遍历结束。按行访问时，地址<b>严格递增</b>，每一步都是相邻的 4 字节——' +
              '这正是 CPU 缓存最喜欢的模式。如果改成按列遍历，每访问一个元素就要跳过 <b>' +
              (N * 4) + ' 字节</b>，缓存命中率会明显下降。' +
              '这就是「存储结构决定程序效率」的一个具体例子。',
            stats: [D.stat('已访问', M * N), D.stat('地址递增', '是'), D.stat('跳行步长', (N * 4) + ' B')]
          });
          return out;
        }
      }
    ]
  });

  /* =========================================================
   * ② 对称矩阵的压缩存储
   * ========================================================= */
  var SN = 4;                       // 4 阶对称矩阵
  var SA_MAX = SN * (SN + 1) / 2;   // 10 个元素
  var SA_BASE = 0x2000;

  var SYM_CODE = [
    '#define n 4',
    '// 对称矩阵满足 a[i][j] == a[j][i]，只需存下三角（含主对角线）',
    '// 共 n(n+1)/2 = 4×5/2 = 10 个元素，而不是 16 个',
    '',
    'ElemType sa[n * (n + 1) / 2 + 1];   // sa[1..10]，下标从 1 开始',
    '',
    '// 取 a[i][j]（1 ≤ i, j ≤ n）',
    'ElemType GetValue(int i, int j) {',
    '    if (i >= j)                          // 下三角：直接查表',
    '        return sa[i * (i - 1) / 2 + j];',
    '    else                                 // 上三角：利用对称性',
    '        return sa[j * (j - 1) / 2 + i];',
    '}',
    '',
    '// 存储密度 = 10 / 16 = 62.5%，省下 37.5% 的空间',
    '// 代价：每次访问都要先判断 i、j 的大小关系，多一个分支'
  ].join('\n');
  var SY = D.code(SYM_CODE);

  function symVal(i, j) {              // 1-based
    return i >= j ? String(i * (i - 1) / 2 + j) : String(j * (j - 1) / 2 + i);
  }

  function symScene(opt) {
    opt = opt || {};
    var cells = [], rowLabs = [], colLabs, i, j;
    colLabs = [];
    for (j = 1; j <= SN; j++) colLabs.push('j=' + j);
    for (i = 1; i <= SN; i++) {
      rowLabs.push('i=' + i);
      for (j = 1; j <= SN; j++) {
        var st = 'normal';
        if (opt.hl) {
          if (opt.hl[0] === i && opt.hl[1] === j) st = 'active';
          else if (opt.mate && opt.mate[0] === i && opt.mate[1] === j) st = 'mate';
        }
        if (opt.upTri && i < j) st = st === 'normal' ? 'empty' : st;
        cells.push({ v: symVal(i, j), state: st, sub: i >= j ? '存' : '对称' });
      }
    }
    // 压缩后的一维数组 sa[1..10]
    var bcells = [];
    for (var t = 1; t <= SA_MAX; t++) {
      var stt = 'normal';
      if (opt.kSel === t) stt = 'active';
      bcells.push(D.cell('elem', String(t), {
        id: 'sa' + t, addr: SA_BASE + (t - 1) * 4, state: stt, flag: 'k=' + t
      }));
    }
    var blocks = [D.blk('sa', SA_BASE, bcells, {
      role: 'arr', cols: 0, perCellAddr: true,
      tag: '压缩后的一维数组 sa[1..' + SA_MAX + ']（' + (SA_MAX * 4) + ' 字节）'
    })];
    return {
      blocks: blocks,
      logic: {
        kind: 'grid', cols: SN, cells: cells,
        rowLabels: rowLabs, colLabels: colLabs,
        caption: '逻辑结构：' + SN + ' 阶对称矩阵（16 个位置，但只需要存 10 个值）'
      }
    };
  }

  var symmatrix = D.register({
    id: 'symmatrix', group: '数组与矩阵', title: '对称矩阵压缩', tag: '压缩存储',
    desc: '对称矩阵 <code>a[i][j] == a[j][i]</code>，上三角的内容全是下三角的重复，' +
      '所以只存<b>下三角</b>，用 <code>k = i(i-1)/2 + j</code> 把二维下标压成一维。' +
      '存储量从 n² 降到 n(n+1)/2；代价是每次访问多一次<b>分支判断</b>。',
    code: SYM_CODE,
    ops: [
      {
        label: '取 a[i][j]（看它落在 sa 的哪一格）',
        params: [D.param('i', 'i', 3, { type: 'number', min: 1, max: SN, width: 40 }),
          D.param('j', 'j', 2, { type: 'number', min: 1, max: SN, width: 40 })],
        run: function (p) {
          var i = Math.max(1, Math.min(SN, parseInt(p.i, 10) || 3));
          var j = Math.max(1, Math.min(SN, parseInt(p.j, 10) || 2));
          var out = [];
          function S(o) {
            var sc = symScene(o);
            out.push(D.snap({
              blocks: sc.blocks, logic: sc.logic, lines: o.lines, note: o.note,
              vars: o.vars || [], stats: o.stats || []
            }));
          }

          S({
            lines: SY.L('ElemType sa[n * (n + 1) / 2 + 1];'),
            note: '4 阶对称矩阵本来要 4×4 = <b>16</b> 个存储单元，' +
              '但只有 <b>10</b> 个不同的值（下三角 + 主对角线）。' +
              '逻辑视图里标「对称」的 6 个格子是重复信息，不需要存。',
            stats: [D.stat('完整存储', '16 个'), D.stat('压缩后', '10 个'), D.stat('存储密度', '62.5%')]
          });

          S({
            hl: [i, j],
            lines: SY.L('if (i >= j)'),
            note: '要取 <code>a[' + i + '][' + j + ']</code>，先判断它在上三角还是下三角：' +
              '<code>i = ' + i + '，j = ' + j + '</code>，' +
              (i >= j ? '满足 <b>i ≥ j</b>，属于下三角，可以直接查表。'
                : '满足 <b>i < j</b>，属于上三角——但可以利用对称性转成 <code>a[' + j + '][' + i + ']</code>。'),
            vars: [D.v('i', i, { type: 'int', addr: 0x7FFC00 }), D.v('j', j, { type: 'int', addr: 0x7FFC04 })],
            stats: [D.stat('i', i), D.stat('j', j), D.stat('位置', i >= j ? '下三角' : '上三角')]
          });

          var I = Math.max(i, j), J = Math.min(i, j);
          var k = I * (I - 1) / 2 + J;
          S({
            hl: [i, j], mate: [j, i], kSel: k,
            lines: SY.L('return sa[i * (i - 1) / 2 + j];'),
            note: '代入公式：<code>k = ' + I + '×' + (I - 1) + '/2 + ' + J + ' = ' + k + '</code>。' +
              '所以 <code>a[' + i + '][' + j + ']</code> 存在一维数组的第 <b>' + k +
              '</b> 个单元，地址 <code>' + D.hex(SA_BASE + (k - 1) * 4) + '</code>。' +
              (i < j ? '存储视图里高亮的正是 sa[' + k + ']，而它的"原始身份"是 a[' + J + '][' + I + ']。' : ''),
            vars: [D.v('i', I, { type: 'int', addr: 0x7FFC00 }), D.v('j', J, { type: 'int', addr: 0x7FFC04 }),
              D.v('k', k, { type: 'int', addr: 0x7FFC08, state: 'active' })],
            stats: [D.stat('k', k), D.stat('地址', D.hex(SA_BASE + (k - 1) * 4)),
            D.stat('压缩率', '37.5%')]
          });

          S({
            hl: [i, j], mate: [j, i], kSel: k,
            lines: SY.L('// 存储密度'),
            note: '<b>权衡</b>：省下 37.5% 的空间，换来每次访问多一个 <code>i ≥ j</code> 的比较和一次除法。' +
              '教材把它叫「存储密度」与「运算时间」的折中——压缩存储从来不是免费的。',
            stats: [D.stat('存储密度', '10/16'), D.stat('节省', '37.5%'),
            D.stat('额外代价', '1 次判断')]
          });
          return out;
        }
      }
    ]
  });

  /* =========================================================
   * ③ 稀疏矩阵的三元组顺序表
   * ========================================================= */
  var SM = 4, SN2 = 5;
  var TS_BASE = 0x3000;
  var TRIPLES = [
    { i: 1, j: 2, e: 3 },
    { i: 2, j: 4, e: 5 },
    { i: 3, j: 1, e: 7 },
    { i: 4, j: 3, e: 2 }
  ];

  var SP_CODE = [
    '#define MAXSIZE 100',
    'typedef struct {',
    '    int      i, j;    // 非零元素的行下标、列下标',
    '    ElemType e;       // 非零元素的值',
    '} Triple;             // 一个三元组占 12 字节',
    '',
    'typedef struct {',
    '    Triple data[MAXSIZE + 1];   // data[0] 不用（教材从 1 开始）',
    '    int mu, nu, tu;             // 行数、列数、非零元个数',
    '} TSMatrix;',
    '',
    '// 4 行 5 列共 20 个元素，只有 4 个非零元 → 存储密度 4/20 = 20%',
    '// 压缩后只需 4 × 12 + 12 = 60 字节，而完整矩阵要 80 字节',
    '',
    '// 代价：失去了随机存取能力！取 a[i][j] 必须从头遍历三元组',
    '// 正因如此，转置、相加等运算才需要专门设计高效算法'
  ].join('\n');
  var SP = D.code(SP_CODE);

  function sparseScene(opt) {
    opt = opt || {};
    var cells = [], rowLabs = [], colLabs = [], i, j;
    for (j = 1; j <= SN2; j++) colLabs.push('j=' + j);
    for (i = 1; i <= SM; i++) {
      rowLabs.push('i=' + i);
      for (j = 1; j <= SN2; j++) {
        var tri = null;
        for (var t = 0; t < TRIPLES.length; t++)
          if (TRIPLES[t].i === i && TRIPLES[t].j === j) tri = TRIPLES[t];
        var st = 'normal';
        if (opt.hl && opt.hl[0] === i && opt.hl[1] === j) st = 'active';
        else if (opt.seen && opt.seen[i + '_' + j]) st = 'done';
        cells.push({
          v: tri ? String(tri.e) : '0',
          state: tri ? st : (tri === null && st === 'normal' ? 'empty' : st),
          sub: tri ? '(' + i + ',' + j + ')' : null
        });
      }
    }
    // 三元组表：头结点 + 每个三元组一块
    var blocks = [];
    blocks.push(D.blk('hdr', TS_BASE, [
      D.cell('idx', String(SM), { state: 'normal' }),
      D.cell('idx', String(SN2), { state: 'normal' }),
      D.cell('idx', String(TRIPLES.length), { state: 'normal' })
    ], { role: 'arr', cols: 3, perCellAddr: true, tag: 'mu=4, nu=5, tu=4' }));

    TRIPLES.forEach(function (t, idx) {
      var base = TS_BASE + 12 + idx * 12;
      var st = (opt.sel === idx) ? 'active' : 'normal';
      blocks.push(D.blk('t' + idx, base, [
        D.cell('i', String(t.i), { state: st }),
        D.cell('j', String(t.j), { state: st }),
        D.cell('e', String(t.e), { state: st })
      ], { role: 'node', cols: 3, perCellAddr: true, state: st, tag: 'data[' + (idx + 1) + ']' }));
    });

    return {
      blocks: blocks,
      logic: {
        kind: 'grid', cols: SN2, cells: cells,
        rowLabels: rowLabs, colLabels: colLabs,
        caption: '逻辑结构：' + SM + '×' + SN2 + ' 稀疏矩阵，20 个位置里只有 ' +
          TRIPLES.length + ' 个非零元'
      }
    };
  }

  var sparse = D.register({
    id: 'sparse', group: '数组与矩阵', title: '稀疏矩阵（三元组）', tag: '压缩存储',
    desc: '稀疏矩阵里绝大多数元素是 0，全存下来太浪费。三元组顺序表只存 <b>(行, 列, 值)</b>，' +
      '存储量正比于<b>非零元个数</b>而不是 n²。代价是<b>失去随机存取</b>：' +
      '想取 <code>a[i][j]</code> 必须遍历三元组表——这正是「压缩存储」必须付出的代价。',
    code: SP_CODE,
    ops: [
      {
        label: '把三元组逐个填回矩阵',
        run: function () {
          var out = [], seen = {};
          function S(o) {
            var sc = sparseScene(o);
            out.push(D.snap({
              blocks: sc.blocks, logic: sc.logic, lines: o.lines, note: o.note,
              vars: o.vars || [], stats: o.stats || []
            }));
          }
          S({
            lines: SP.L('} TSMatrix;'),
            note: '稀疏矩阵的三元组表：<b>头结点</b>（mu/nu/tu）后面跟着 ' + TRIPLES.length +
              ' 个三元组，每个 12 字节。<b>它们是按行优先顺序连续存放的</b>，所以块与块地址相邻。',
            stats: [D.stat('非零元', TRIPLES.length), D.stat('总元素', SM * SN2), D.stat('存储密度', '20%')]
          });

          TRIPLES.forEach(function (t, idx) {
            seen[t.i + '_' + t.j] = true;
            S({
              sel: idx, seen: seen, hl: [t.i, t.j],
              lines: SP.L('} Triple;'),
              note: '读三元组 <code>data[' + (idx + 1) + '] = (' + t.i + ', ' + t.j + ', ' + t.e +
                ')</code>：行下标 <b>' + t.i + '</b>、列下标 <b>' + t.j + '</b>、值 <b>' + t.e +
                '</b> → 填回矩阵的 <code>a[' + t.i + '][' + t.j + ']</code>。' +
                '三元组里存的<b>都是整数下标</b>，没有指针，也没有地址。',
              stats: [D.stat('已填', idx + 1), D.stat('当前三元组', 'k=' + (idx + 1)),
              D.stat('字节', '12 B')]
            });
          });

          S({
            lines: SP.L('// 代价：失去了随机存取能力'),
            note: '填完了。<b>请注意代价</b>：如果现在有人要问「a[2][3] 是多少」，' +
              '程序只能<b>从头遍历</b> ' + TRIPLES.length + ' 个三元组去找 (2,3)，找不到就是 0。' +
              '完整的二维数组是 O(1)，三元组是 O(t)——压缩省了空间，输了时间。',
            stats: [D.stat('非零元', TRIPLES.length), D.stat('查询复杂度', 'O(t)'),
            D.stat('空间', 'O(t) 而非 O(n²)')]
          });
          return out;
        }
      }
    ]
  });

})();
