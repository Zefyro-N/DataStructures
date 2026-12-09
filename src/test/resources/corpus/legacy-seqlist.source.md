# legacy-seqlist.cpp

- **来源**：`legacy/js/modules/linear.js` 里的 `NL_CODE`（本项目网页版内置的单链表示例）
- **采集日期**：2026-12-09
- **为什么进语料**：这是"只差一点"的典型——算法完全在能力范围内，只用了 C++ 的 `new/delete`
  而不是 `malloc/free`。必须判②档（给出 `malloc/free` 的改写建议），**不能**判③档，
  否则会把大量"其实改一行就能演示"的作业推走。
- **期望**：②档，原因正确（点名 new/delete、给出替换写法）
