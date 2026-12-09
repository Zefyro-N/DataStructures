#define N 8

// 顺序查找（带监视哨，教材 9.1 节 Search_Seq 写法）
// a[0] 放要查的关键字当"哨兵"：这样循环里就不必每次都判断下标是否越界
int Search_Seq(int a[], int n, int key) {
    int i;
    a[0] = key;                     // 哨兵
    i = n;                          // 从表尾往前找
    while (a[i] != key) i--;
    return i;                       // 返回 0 表示没找到（走到哨兵才停）
}

void SeqSearchDemo() {
    // 演示用；教材为从输入读入。a[0] 空出来做哨兵
    int a[9];
    a[1] = 12; a[2] = 21; a[3] = 34; a[4] = 45;
    a[5] = 56; a[6] = 67; a[7] = 78; a[8] = 89;
    int p = Search_Seq(a, 8, 45);           // 命中
    if (p != 0) printf("找到 45，位置 = %d\n", p);
    else printf("没找到 45\n");
    p = Search_Seq(a, 8, 50);               // 未命中：会一直走到哨兵
    if (p != 0) printf("找到 50，位置 = %d\n", p);
    else printf("没找到 50（走到哨兵 a[0] 才停）\n");
}
