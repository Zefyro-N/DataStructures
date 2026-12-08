/* ============================================================
 * app.js —— 装配层
 * 侧边导航 / 操作面板 / 播放器 / 三视图 的接线
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  var groups = ['线性表', '栈与队列', '数组与矩阵', '树与二叉树', '图'];
  var cur = null;       // 当前模块
  var curOp = -1;

  /* ---------------- DOM ---------------- */
  var $ = function (s) { return document.querySelector(s); };
  var nav = $('#nav'), opsEl = $('#ops'), titleEl = $('#title'), descEl = $('#desc');
  var noteEl = $('#note'), noteIdx = $('#noteIdx'), statsEl = $('#stats');
  var counter = $('#counter'), seek = $('#seek'), speed = $('#speed');
  var btnPlay = $('#btnPlay');

  /* ---------------- 播放器 ---------------- */
  var player = new D.Player(function (snap, i, n) {
    D.CodeView.highlight(snap ? snap.lines : []);
    D.LogicView.render(snap);
    D.MemView.render(snap);

    noteEl.innerHTML = snap ? snap.note : '—';
    noteIdx.textContent = '#' + (n ? i + 1 : 0);
    statsEl.innerHTML = (snap && snap.stats || []).map(function (s) {
      return '<span class="stat">' + D.esc(s.k) + ' <b>' + D.esc(s.v) + '</b></span>';
    }).join('');
    counter.textContent = (n ? i + 1 : 0) + ' / ' + n;
    seek.max = Math.max(0, n - 1);
    seek.value = i;
    btnPlay.textContent = player.isPlaying() ? '⏸ 暂停' : '▶ 播放';
  });

  /* ---------------- 导航 ---------------- */
  function buildNav() {
    var html = '';
    groups.forEach(function (g) {
      var list = D.modules.filter(function (m) { return m.group === g; });
      if (!list.length) return;
      html += '<div class="nav-group"><h4>' + D.esc(g) + '</h4>';
      list.forEach(function (m) {
        html += '<div class="nav-item" data-id="' + m.id + '">' +
          '<span>' + D.esc(m.title) + '</span>' +
          (m.tag ? '<span class="ni-tag">' + D.esc(m.tag) + '</span>' : '') +
          '</div>';
      });
      html += '</div>';
    });
    nav.innerHTML = html;
  }

  function selectModule(id) {
    var m = D.modules.filter(function (x) { return x.id === id; })[0];
    if (!m) return;
    cur = m;
    player.stop();
    Array.prototype.forEach.call(nav.children, function (g) {
      Array.prototype.forEach.call(g.querySelectorAll('.nav-item'), function (it) {
        it.classList.toggle('active', it.getAttribute('data-id') === id);
      });
    });
    titleEl.textContent = m.title;
    descEl.innerHTML = m.desc || '';
    D.CodeView.setCode(m._codeLines || (m._codeLines = D.code(m.code).lines));
    buildOps(m);
    if (m.ops && m.ops.length) runOp(0);
    else { player.load([]); }
  }

  /* ---------------- 操作面板 ---------------- */
  function buildOps(m) {
    opsEl.innerHTML = '';
    (m.ops || []).forEach(function (op, idx) {
      var wrap = document.createElement('div');
      wrap.className = 'op';
      var params = op.params || [];
      if (params.length) {
        wrap.innerHTML = '<span class="op-label">' + D.esc(op.label) + '</span>';
        params.forEach(function (p) {
          var inp = document.createElement('input');
          inp.type = p.type === 'number' ? 'number' : 'text';
          inp.value = p.value != null ? p.value : '';
          if (p.min != null) inp.min = p.min;
          if (p.max != null) inp.max = p.max;
          inp.title = p.label + (p.hint ? ' — ' + p.hint : '');
          inp.style.width = (p.width || 52) + 'px';
          inp.setAttribute('data-param', p.name);
          wrap.appendChild(inp);
          inp.addEventListener('keydown', function (e) {
            if (e.key === 'Enter') { runOpEl(wrap, m, idx); }
          });
        });
        var btn = document.createElement('button');
        btn.className = 'op-run';
        btn.textContent = '执行';
        btn.addEventListener('click', function () { runOpEl(wrap, m, idx); });
        wrap.appendChild(btn);
      } else {
        var b2 = document.createElement('button');
        b2.className = 'op-run';
        b2.textContent = op.label;
        b2.addEventListener('click', function () { runOp(idx, wrap); });
        wrap.appendChild(b2);
      }
      opsEl.appendChild(wrap);
    });
    opsEl._opWraps = Array.prototype.slice.call(opsEl.children);
  }

  function runOpEl(wrap, m, idx) {
    var params = {};
    Array.prototype.forEach.call(wrap.querySelectorAll('input[data-param]'), function (inp) {
      params[inp.getAttribute('data-param')] = inp.value;
    });
    runOp(idx, wrap, params);
  }

  function runOp(idx, wrap, params) {
    if (!cur) return;
    var op = cur.ops[idx];
    if (!op) return;
    curOp = idx;
    Array.prototype.forEach.call(opsEl.querySelectorAll('.op'), function (w) {
      w.style.boxShadow = '';
    });
    if (wrap) wrap.style.boxShadow = '0 0 0 2px #bcd3ff';
    var res;
    try {
      res = op.run(params || {});
    } catch (err) {
      console.error(err);
      noteEl.textContent = '执行出错：' + err.message;
      return;
    }
    var steps = res && res.steps ? res.steps : res;
    if (!steps || !steps.length) { noteEl.textContent = '（没有产生步骤）'; return; }
    player.load(steps);
    player.go(0);
  }

  /* ---------------- 控制条 ---------------- */
  Array.prototype.forEach.call(document.querySelectorAll('#controls [data-act]'), function (b) {
    b.addEventListener('click', function () {
      var a = b.getAttribute('data-act');
      if (a === 'first') player.first();
      else if (a === 'prev') { player.stop(); player.prev(); }
      else if (a === 'next') { player.stop(); player.next(); }
      else if (a === 'last') player.last();
      else if (a === 'play') { player.toggle(); btnPlay.textContent = player.isPlaying() ? '⏸ 暂停' : '▶ 播放'; }
    });
  });

  seek.addEventListener('input', function () {
    player.stop();
    btnPlay.textContent = '▶ 播放';
    player.go(parseInt(seek.value, 10) || 0);
  });

  speed.addEventListener('input', function () {
    // 滑块越靠左越快（值小 = 间隔短）
    player.setSpeed(parseInt(speed.value, 10));
    if (player.isPlaying()) { player.stop(); player.play(); }
  });
  speed.value = 800;
  player.setSpeed(800);

  /* ---------------- 键盘 ---------------- */
  document.addEventListener('keydown', function (e) {
    var t = e.target;
    if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA')) return;
    if (e.key === 'ArrowRight') { player.stop(); player.next(); e.preventDefault(); }
    else if (e.key === 'ArrowLeft') { player.stop(); player.prev(); e.preventDefault(); }
    else if (e.key === ' ') { player.toggle(); btnPlay.textContent = player.isPlaying() ? '⏸ 暂停' : '▶ 播放'; e.preventDefault(); }
    else if (e.key === 'Home') { player.first(); e.preventDefault(); }
    else if (e.key === 'End') { player.last(); e.preventDefault(); }
  });

  /* ---------------- 尺寸变化后重绘箭头 ---------------- */
  var rt = null;
  window.addEventListener('resize', function () {
    clearTimeout(rt);
    rt = setTimeout(function () {
      var snap = player.steps[player.i];
      if (snap) D.MemView.drawArrows(snap);
    }, 120);
  });

  // 面板滚动时箭头会错位？—— 箭头层随内容一起滚动，无需处理。

  /* ---------------- 启动 ---------------- */
  D.CodeView.init($('#codeView'));
  D.LogicView.init($('#logicView'));
  D.MemView.init($('#memView'));

  buildNav();
  nav.addEventListener('click', function (e) {
    var it = e.target.closest('.nav-item');
    if (it) selectModule(it.getAttribute('data-id'));
  });

  // 供自动化验证使用（不影响正常使用）
  window.__ds = {
    modules: D.modules,
    player: player,
    select: selectModule,
    runOp: runOp,
    current: function () { return cur; }
  };

  if (D.modules.length) selectModule(D.modules[0].id);

})();
