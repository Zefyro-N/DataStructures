/* ============================================================
 * player.js —— 步骤播放器
 * 只做一件事：在一维步骤数组上移动游标，并通知外部渲染。
 * 支持：首/前/后/尾、自动播放、调速、拖动定位、循环保护。
 * ============================================================ */
(function () {
  'use strict';
  var D = window.DSViz;

  function Player(onFrame) {
    this.steps = [];
    this.i = 0;
    this.timer = null;
    this.speed = 800;
    this.onFrame = onFrame || function () { };
  }

  Player.prototype.load = function (steps) {
    this.stop();
    this.steps = steps || [];
    this.i = 0;
    this.emit();
  };

  Player.prototype.count = function () { return this.steps.length; };

  Player.prototype.emit = function () {
    var s = this.steps[this.i] || null;
    this.onFrame(s, this.i, this.steps.length, this);
  };

  Player.prototype.go = function (i) {
    if (!this.steps.length) return;
    var n = this.steps.length;
    this.i = Math.max(0, Math.min(n - 1, i));
    this.emit();
  };

  Player.prototype.next = function () {
    if (this.i >= this.steps.length - 1) { this.stop(); return false; }
    this.i++; this.emit();
    return true;
  };

  Player.prototype.prev = function () {
    if (this.i <= 0) return false;
    this.i--; this.emit();
    return true;
  };

  Player.prototype.first = function () { this.go(0); };
  Player.prototype.last = function () { this.go(this.steps.length - 1); };

  Player.prototype.setSpeed = function (ms) { this.speed = Math.max(80, ms | 0); };

  Player.prototype.isPlaying = function () { return !!this.timer; };

  Player.prototype.play = function () {
    var self = this;
    if (this.timer) return;
    if (!this.steps.length) return;
    if (this.i >= this.steps.length - 1) this.i = 0, this.emit();
    this.timer = setTimeout(function tick() {
      var moved = self.next();
      if (!moved || self.i >= self.steps.length - 1) { self.stop(); return; }
      self.timer = setTimeout(tick, self.speed);
    }, this.speed);
  };

  Player.prototype.stop = function () {
    if (this.timer) { clearTimeout(this.timer); this.timer = null; }
  };

  Player.prototype.toggle = function () {
    if (this.timer) this.stop(); else this.play();
  };

  D.Player = Player;

})();
