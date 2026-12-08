/* ============================================================
 * modules/stackqueue.js —— 第 3 章 栈和队列
 *   ① 顺序栈 SqStack     top 是一个"下标"，出栈后数据仍残留在内存里
 *   ② 循环队列 SqQueue   front/rear 用取模实现回绕，队空/队满判定是难点
 *   ③ 链队列  LinkQueue  队头队尾两个指针 + 头结点
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  /* =========================================================
   * ① 顺序栈
   * ========================================================= */
  var MAXS = 8;
  var STK_BASE = 0x1000;

  var STK_CODE = [
    '#define MAXSIZE 8                // 演示用',
    'typedef struct {',
    '    ElemType *base;   // 栈底指针，指向连续空间起点',
    '    ElemType *top;    // 栈顶指针，指向"栈顶元素的下一个"',
    '    int       stacksize;',
    '} SqStack;',
    '',
    'Status Push(SqStack &S, ElemType e) {',
    '    if (S.top - S.base >= S.stacksize) return OVERFLOW;',
    '    *S.top++ = e;                // 先存入，再让 top 上移一格',
    '    return OK;',
    '}',
    '',
    'Status Pop(SqStack &S, ElemType &e) {',
    '    if (S.top == S.base) return ERROR;   // 空栈',
    '    e = *--S.top;                // 先让 top 下移，再取值',
    '    return OK;',
    '}'
  ].join('\n');
  var SK = D.code(STK_CODE);

  function stkScene(arr, top, states, opt) {
    opt = opt || {};
    states = states || {};
    var cells = [], k;
    for (k = 0; k < MAXS; k++) {
      var v = arr[k];
      var st = states[k] || (k < top ? 'normal' : (v != null ? 'dim' : 'empty'));
      cells.push(D.cell('elem', v == null ? '·' : String(v), {
        id: 'k' + k, addr: STK_BASE + k * 4, state: st
      }));
    }
    var blocks = [D.blk('stk', STK_BASE, cells, {
      role: 'arr', cols: MAXS, perCellAddr: true,
      tag: '栈的连续空间（' + MAXS + ' × 4 = ' + (MAXS * 4) + ' 字节）'
    })];

    var vars = [
      D.v('base', D.hex(STK_BASE), { type: 'ElemType *', ref: 'k0', addr: 0x7FFC00 }),
      D.v('top', D.hex(STK_BASE + top * 4), {
        type: 'ElemType *', ref: (top < MAXS ? 'k' + top : null),
        addr: 0x7FFC04, state: 'active'
      }),
      D.v('stacksize', MAXS, { type: 'int', addr: 0x7FFC08 })
    ];

    var nodes = [];
    for (k = 0; k < top; k++) {
      nodes.push({
        id: 'k' + k, label: arr[k] == null ? '·' : String(arr[k]),
        sub: '[' + k + ']', state: states[k] || 'normal'
      });
    }
    var marks = [];
    if (nodes.length) {
      marks.push({ id: nodes[nodes.length - 1].id, text: 'top', side: 'right' });
      marks.push({ id: nodes[0].id, text: 'base', side: 'left' });
    }
    return {
      blocks: blocks, vars: vars,
      logic: {
        kind: 'vlist', nodes: nodes, edges: [], marks: marks,
        caption: '逻辑结构：栈（LIFO）—— 只允许在栈顶一端插入和删除，n = ' + top
      }
    };
  }

  var seqstack = D.register({
    id: 'seqstack', group: '栈与队列', title: '顺序栈 SqStack', tag: '顺序存储',
    desc: '栈的「后进先出」不是靠搬数据实现的，而是靠<b>一个 top 指针</b>：' +
      '入栈只是把值写到 top 处再上移，出栈只是把 top 下移。<b>数据从来不动</b>。' +
      '所以出栈之后，那块内存里的旧值依然在——这就是存储视图里灰色的那一格。',
    code: STK_CODE,
    ops: [
      {
        label: '入栈 a b c，再出栈两次',
        run: function () {
          var arr = new Array(MAXS);
          var top = 0;
          var out = [];
          function S(o) {
            var sc = stkScene(arr, top, o.states, {});
            out.push(D.snap({
              blocks: sc.blocks, vars: sc.vars, logic: sc.logic,
              lines: o.lines, note: o.note,
              stats: o.stats || [D.stat('栈中元素', top), D.stat('容量', MAXS)]
            }));
          }

          S({
            lines: SK.L('Status Push'),
            note: '空栈：<code>base == top</code>，两者都指向地址 <code>' +
              D.hex(STK_BASE) + '</code>。栈的空间是一整块连续内存。',
            stats: [D.stat('栈中元素', 0), D.stat('容量', MAXS), D.stat('top-base', 0)]
          });

          ['a', 'b', 'c'].forEach(function (ch, idx) {
            arr[top] = ch;
            var st = {}; st[top] = 'new';
            S({
              states: st,
              lines: SK.L('*S.top++ = e;'),
              note: '入栈 <code>' + ch + '</code>：<code>*S.top++ = e</code> 等价于' +
                '「先写 <code>*(base+' + top + ') = ' + ch + '</code>，再 <code>top++</code>」。' +
                'top 现在的地址是 <code>' + D.hex(STK_BASE + (top + 1) * 4) + '</code>。',
              stats: [D.stat('栈中元素', top + 1), D.stat('容量', MAXS), D.stat('top-base', top + 1)]
            });
            top++;
          });

          S({
            lines: SK.L('Status Pop'),
            note: '此时栈中有 ' + top + ' 个元素，top 指向下标 ' + top + ' 的<b>空位</b>。' +
              '注意：<code>top</code> 不是指向栈顶元素，而是指向栈顶元素的<b>下一个位置</b>。',
            stats: [D.stat('栈中元素', top), D.stat('容量', MAXS), D.stat('top-base', top)]
          });

          for (var t = 0; t < 2; t++) {
            var val = arr[top - 1];
            var st2 = {}; st2[top - 1] = 'active';
            S({
              states: st2,
              lines: SK.L('e = *--S.top;'),
              note: '出栈：<code>e = *--S.top</code> 先把 top 下移一格，再取出该地址的值 ' +
                '<code>' + val + '</code>。<b>数据并没有被删除</b>。',
              stats: [D.stat('栈中元素', top - 1), D.stat('容量', MAXS), D.stat('top-base', top - 1)]
            });
            top--;
            S({
              states: (function () { var s = {}; s[top] = 'dim'; return s; })(),
              lines: SK.L('return OK;'),
              note: 'top 已退到下标 ' + top + '。但你看存储视图：下标 ' + top +
                ' 的格子里 <code>' + val + '</code> <b>还在</b>（灰色），' +
                '只是 <code>top</code> 不再承认它属于栈。' +
                '下次入栈会直接覆盖它——这就是「逻辑删除、物理残留」。',
              stats: [D.stat('栈中元素', top), D.stat('容量', MAXS), D.stat('残留单元', 1)]
            });
          }
          return out;
        }
      },
      {
        label: '入栈直到溢出',
        run: function () {
          var arr = new Array(MAXS);
          var top = 0;
          var out = [];
          function S(o) {
            var sc = stkScene(arr, top, o.states, {});
            out.push(D.snap({
              blocks: sc.blocks, vars: sc.vars, logic: sc.logic,
              lines: o.lines, note: o.note,
              stats: o.stats || [D.stat('栈中元素', top), D.stat('容量', MAXS)]
            }));
          }
          var seqv = ['1', '2', '3', '4', '5', '6', '7', '8', '9'];
          S({ lines: SK.L('Status Push'), note: '从这个空栈开始，连续入栈 1…9，看第 9 个会怎样。' });
          for (var i = 0; i < seqv.length; i++) {
            if (top >= MAXS) {
              S({
                lines: SK.L('if (S.top - S.base >= S.stacksize)'),
                note: '<b>栈满！</b><code>top - base = ' + (top) + ' = stacksize</code>，' +
                  '返回 <code>OVERFLOW</code>，第 ' + (i + 1) + ' 个元素 <code>' + seqv[i] +
                  '</code> 被拒绝。顺序栈的容量在定义时就固定了——这是它和链栈最大的区别。',
                stats: [D.stat('栈中元素', top), D.stat('容量', MAXS), D.stat('状态', 'OVERFLOW')]
              });
              break;
            }
            var st = {}; st[top] = 'new';
            arr[top] = seqv[i];
            S({
              states: st,
              lines: SK.L('*S.top++ = e;'),
              note: '入栈 <code>' + seqv[i] + '</code>，写入地址 <code>' + D.hex(STK_BASE + top * 4) +
                '</code>，top 上移到 <code>' + D.hex(STK_BASE + (top + 1) * 4) + '</code>。',
              stats: [D.stat('栈中元素', top + 1), D.stat('容量', MAXS), D.stat('栈空?', '否')]
            });
            top++;
          }
          return out;
        }
      }
    ]
  });

  /* =========================================================
   * ② 循环队列
   * ========================================================= */
  var MAXQ = 8;
  var Q_BASE = 0x2000;

  var Q_CODE = [
    '#define MAXQSIZE 8               // 演示用',
    'typedef struct {',
    '    ElemType *base;              // 连续空间的首地址',
    '    int       front;             // 队头指针，指向队头元素',
    '    int       rear;   // 指向队尾元素的"下一个"',
    '} SqQueue;',
    '',
    'Status EnQueue(SqQueue &Q, ElemType e) {',
    '    if ((Q.rear+1) % MAXQSIZE == Q.front) return ERROR; // 队满',
    '    Q.base[Q.rear] = e;',
    '    Q.rear = (Q.rear + 1) % MAXQSIZE;   // 取模实现"回绕"',
    '    return OK;',
    '}',
    '',
    'Status DeQueue(SqQueue &Q, ElemType &e) {',
    '    if (Q.front == Q.rear) return ERROR;  // 队空',
    '    e = Q.base[Q.front];',
    '    Q.front = (Q.front + 1) % MAXQSIZE;',
    '    return OK;',
    '}'
  ].join('\n');
  var QQ = D.code(Q_CODE);

  function queScene(arr, front, rear, states, opt) {
    opt = opt || {};
    states = states || {};
    var cells = [], k, used = [];
    for (k = 0; k < MAXQ; k++) {
      var occupied = false;
      for (var p = front; p !== rear; p = (p + 1) % MAXQ) { if (p === k) occupied = true; }
      used.push(occupied);
      cells.push(D.cell('elem', arr[k] == null ? '·' : String(arr[k]), {
        id: 'q' + k, addr: Q_BASE + k * 4,
        state: states[k] || (occupied ? 'normal' : (arr[k] != null ? 'dim' : 'empty')),
        flag: occupied ? '' : ''
      }));
    }
    var blocks = [D.blk('queue', Q_BASE, cells, {
      role: 'arr', cols: MAXQ, perCellAddr: true,
      tag: '队列的连续空间（' + MAXQ + ' × 4 字节）'
    })];
    var vars = [
      D.v('front', front, { type: 'int', ref: 'q' + front, addr: 0x7FFC00, state: 'active' }),
      D.v('rear', rear, { type: 'int', ref: 'q' + rear, addr: 0x7FFC04, state: 'active' })
    ];

    var nodes = [], edges = [];
    for (k = 0; k < MAXQ; k++) {
      nodes.push({
        id: 'q' + k, label: arr[k] == null ? '·' : String(arr[k]),
        sub: String(k), state: states[k] || (used[k] ? 'normal' : 'dim')
      });
      if (k < MAXQ - 1) edges.push({ from: 'q' + k, to: 'q' + (k + 1), kind: 'link' });
    }
    edges.push({ from: 'q' + (MAXQ - 1), to: 'q0', kind: 'next' });  // 首尾相接
    var marks = [
      { id: 'q' + front, text: 'front', side: 'top', index: true },
      { id: 'q' + rear, text: 'rear', side: 'bottom', index: true }
    ];
    return {
      blocks: blocks, vars: vars,
      logic: {
        kind: 'list', nodes: nodes, edges: edges, marks: marks,
        caption: '逻辑结构：队列（FIFO），但数组是"首尾相接"的——下标 ' +
          (MAXQ - 1) + ' 的下一个回到 0'
      }
    };
  }

  var cirqueue = D.register({
    id: 'cirqueue', group: '栈与队列', title: '循环队列 SqQueue', tag: '顺序存储',
    desc: '队列要求「一头进、另一头出」。若用普通数组，出队后前面会形成<b>假溢出</b>的空洞；' +
      '循环队列让下标<b>取模回绕</b>，把数组看成首尾相接的环。' +
      '代价是必须牺牲一个单元来区分「队空」和「队满」——这是本章最经典的设计权衡。',
    code: Q_CODE,
    ops: [
      {
        label: '入队 a b c，出队 a，再入队 d e f g',
        run: function () {
          var arr = new Array(MAXQ);
          var front = 0, rear = 0;
          var out = [];
          function S(o) {
            var sc = queScene(arr, front, rear, o.states, {});
            out.push(D.snap({
              blocks: sc.blocks, vars: sc.vars, logic: sc.logic,
              lines: o.lines, note: o.note,
              stats: o.stats || [
                D.stat('元素个数', (rear - front + MAXQ) % MAXQ),
                D.stat('front', front), D.stat('rear', rear)
              ]
            }));
          }
          function cnt() { return (rear - front + MAXQ) % MAXQ; }

          S({
            lines: QQ.L('Status EnQueue'),
            note: '初始：<code>front = rear = 0</code>。<b>队空的条件就是 front == rear</b>。',
            stats: [D.stat('元素个数', 0), D.stat('front', 0), D.stat('rear', 0)]
          });

          function enq(ch) {
            arr[rear] = ch;
            var st = {}; st[rear] = 'new';
            S({
              states: st,
              lines: QQ.L('Q.base[Q.rear] = e;', 'Q.rear = (Q.rear + 1) % MAXQSIZE;'),
              note: '入队 <code>' + ch + '</code>：先写 <code>base[' + rear + ']</code>（地址 <code>' +
                D.hex(Q_BASE + rear * 4) + '</code>），再 <code>rear = (' + rear + '+1) % ' + MAXQ +
                ' = ' + ((rear + 1) % MAXQ) + '</code>。',
              stats: [D.stat('元素个数', cnt() + 1), D.stat('front', front), D.stat('rear', (rear + 1) % MAXQ)]
            });
            rear = (rear + 1) % MAXQ;
          }
          function deq() {
            var st = {}; st[front] = 'active';
            S({
              states: st,
              lines: QQ.L('e = Q.base[Q.front];', 'Q.front = (Q.front + 1) % MAXQSIZE;'),
              note: '出队：取走 <code>base[' + front + '] = ' + arr[front] + '</code>，然后 ' +
                '<code>front = (' + front + '+1) % ' + MAXQ + ' = ' + ((front + 1) % MAXQ) + '</code>。' +
                '注意<b>数据不会真的被搬走或清除</b>，只是 front 越过了它。',
              stats: [D.stat('元素个数', cnt() - 1), D.stat('front', (front + 1) % MAXQ), D.stat('rear', rear)]
            });
            front = (front + 1) % MAXQ;
          }

          enq('a'); enq('b'); enq('c');
          deq();
          ['d', 'e', 'f', 'g'].forEach(function (ch) {
            if ((rear + 1) % MAXQ === front) {
              S({
                lines: QQ.L('if ((Q.rear + 1) % MAXQSIZE == Q.front)'),
                note: '<b>队满！</b><code>(rear+1) % ' + MAXQ + ' == front</code>，' +
                  '<code>' + ch + '</code> 入队失败。虽然数组里还有 1 个物理空位（下标 ' +
                  ((rear + 1) % MAXQ) + ' 之前那个），但循环队列<b>故意浪费一个单元</b>，' +
                  '否则 front == rear 就无法同时表示"空"和"满"了。',
                stats: [D.stat('元素个数', cnt()), D.stat('front', front), D.stat('rear', rear),
                D.stat('状态', '队满')]
              });
              return;
            }
            enq(ch);
          });

          S({
            lines: QQ.L('Status DeQueue'),
            note: '演示结束。<b>关键结论</b>：整个过程中元素从来没有被"移动"过，' +
              '只有 <code>front</code> / <code>rear</code> 两个下标在环上跑。' +
              '这就是循环队列能用 O(1) 完成入队出队的原因；' +
              '而队列中元素的真实个数是 <code>(rear - front + MAXQSIZE) % MAXQSIZE</code>。',
            stats: [D.stat('元素个数', cnt()), D.stat('front', front), D.stat('rear', rear)]
          });
          return out;
        }
      }
    ]
  });

  /* =========================================================
   * ③ 链队列
   * ========================================================= */
  var LQ_CODE = [
    'typedef struct QNode {',
    '    ElemType       data;',
    '    struct QNode  *next;',
    '} QNode, *QueuePtr;',
    '',
    'typedef struct {',
    '    QueuePtr front;   // 队头指针，指向头结点',
    '    QueuePtr rear;    // 队尾指针，指向最后一个结点',
    '} LinkQueue;',
    '',
    'Status EnQueue(LinkQueue &Q, ElemType e) {',
    '    QNode *p = new QNode;',
    '    p->data = e; p->next = NULL;',
    '    Q.rear->next = p;   // 把新结点挂到队尾之后',
    '    Q.rear = p;         // 队尾指针后移',
    '    return OK;',
    '}',
    '',
    'Status DeQueue(LinkQueue &Q, ElemType &e) {',
    '    if (Q.front == Q.rear) return ERROR;   // 空队列',
    '    QNode *p = Q.front->next;',
    '    e = p->data;',
    '    Q.front->next = p->next;',
    '    if (Q.rear == p) Q.rear = Q.front;     // 删的是最后一个结点',
    '    delete p;',
    '    return OK;',
    '}'
  ].join('\n');
  var LQ = D.code(LQ_CODE);

  var linkqueue = D.register({
    id: 'linkqueue', group: '栈与队列', title: '链队列 LinkQueue', tag: '链式存储',
    desc: '链队列不该有「溢出」问题：容量随需求增长。代价是每个元素多花一个指针域，' +
      '而且访问必须顺链走。存储视图里能看到队头、队尾两个指针各自指向哪里。',
    code: LQ_CODE,
    ops: [
      {
        label: '入队 a b c，再出队 a',
        run: function () {
          var pool = D.pool({ align: 20, start: 0x2F80, count: 24, seed: 31 });
          var nodes = [], byId = {}, seq = 0;
          function mk(id, data) {
            var n = { id: id, addr: pool.alloc(), data: data, next: null };
            nodes.push(n); byId[id] = n; return n;
          }
          var h = mk('H', null);
          var front = 'H', rear = 'H';
          var out = [], states = {};

          function S(o) {
            states = o.states || {};
            var blocks = [];
            nodes.forEach(function (n) {
              var st = states[n.id] || 'normal';
              blocks.push(D.blk(n.id, n.addr, [
                D.cell('data', n.id === 'H' ? '—' : String(n.data == null ? '?' : n.data), { state: st }),
                D.cell('next', n.next ? D.hex(byId[n.next].addr) : 'NULL', { ref: n.next, state: st })
              ], { state: st, tag: n.id === 'H' ? '头结点' : '结点 ' + n.data }));
            });
            var order = [], id = 'H', g = 0;
            while (id && g++ < 30 && order.indexOf(id) < 0) { order.push(id); id = byId[id].next; }
            var lnodes = order.map(function (nid) {
              return {
                id: nid, label: nid === 'H' ? 'head' : String(byId[nid].data),
                sub: D.hex(byId[nid].addr), state: states[nid] || 'normal'
              };
            });
            var edges = [];
            order.forEach(function (nid) {
              var nd = byId[nid];
              if (nd.next) edges.push({ from: nid, to: nd.next, kind: 'next' });
            });
            var last = order[order.length - 1];
            if (last && !byId[last].next) {
              lnodes.push({ id: '__null', label: 'NULL', kind: 'null' });
              edges.push({ from: last, to: '__null', kind: 'next' });
            }
            out.push(D.snap({
              blocks: blocks,
              vars: [
                D.v('Q.front', D.hex(byId[front].addr), { type: 'QueuePtr', ref: front, addr: 0x7FFC00, state: 'active' }),
                D.v('Q.rear', D.hex(byId[rear].addr), { type: 'QueuePtr', ref: rear, addr: 0x7FFC04, state: 'active' })
              ],
              logic: {
                kind: 'list', nodes: lnodes, edges: edges,
                marks: [
                  { id: front, text: 'front', side: 'top' },
                  { id: rear, text: 'rear', side: 'bottom' }
                ],
                caption: '逻辑结构：链队列——队头出、队尾进，两端各一个指针'
              },
              lines: o.lines, note: o.note, stats: o.stats || []
            }));
          }

          S({
            lines: LQ.L('Status EnQueue'),
            note: '空队列：<code>front == rear</code>，两者都指向头结点（地址 <code>' +
              D.hex(h.addr) + '</code>）。',
            stats: [D.stat('元素个数', 0), D.stat('判断空', 'front==rear')]
          });

          ['a', 'b', 'c'].forEach(function (ch) {
            var id = 'N' + (++seq);
            var n = mk(id, null);
            S({
              states: (function () { var s = {}; s[id] = 'new'; return s; })(),
              lines: LQ.L('QNode *p = new QNode;'),
              note: '入队 <code>' + ch + '</code>：先申请结点，地址 <code>' + D.hex(n.addr) + '</code>。',
              stats: [D.stat('元素个数', seq)]
            });
            n.data = ch;
            byId[rear].next = id;
            rear = id;
            S({
              states: (function () { var s = {}; s[id] = 'new'; return s; })(),
              lines: LQ.L('Q.rear->next = p;', 'Q.rear = p;'),
              note: '把新结点挂到队尾之后（<code>rear->next = p</code>），再让 rear 后移。' +
                '整个过程<b>只动两个指针</b>，不搬任何数据，也不需要考虑"容量"。',
              stats: [D.stat('元素个数', seq), D.stat('判断空', 'front==rear')]
            });
          });

          var p1 = byId[h.next];
          var st1 = {}; st1[p1.id] = 'active'; st1.H = 'active';
          S({
            states: st1,
            lines: LQ.L('QNode *p = Q.front->next;', 'e = p->data;'),
            note: '出队：<code>p = front->next</code> 指向队头元素 <code>' + p1.data + '</code>。',
            stats: [D.stat('元素个数', 3)]
          });
          byId.H.next = p1.next;
          var st2 = {}; st2[p1.id] = 'dead';
          S({
            states: st2,
            lines: LQ.L('Q.front->next = p->next;'),
            note: '<code>front->next = p->next</code>：头结点越过 p。' +
              '注意<b>只有队头才需要改 front</b>，rear 保持不变。',
            stats: [D.stat('元素个数', 2)]
          });
          pool.release(p1.addr);
          S({
            states: st2,
            lines: LQ.L('delete p;'),
            note: '<code>delete p</code>：地址 <code>' + D.hex(p1.addr) +
              '</code> 被释放，下次 <code>new</code> 可以复用它。节点已不挂在链上，灰块只剩脏数据。',
            stats: [D.stat('元素个数', 2), D.stat('空间', 'O(n)')]
          });
          return out;
        }
      }
    ]
  });

})();
