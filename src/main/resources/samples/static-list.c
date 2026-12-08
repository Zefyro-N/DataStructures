#define MAXSIZE 8
typedef struct {
    ElemType data;
    int      cur;    // 游标：存"下一个元素的下标"，不是地址！
} component, SLinkList[MAXSIZE];

// 静态链表：用数组模拟链表，游标代替指针
void StaticListDemo() {
    SLinkList S;
    int i;
    for (i = 0; i < MAXSIZE; i++) { S[i].cur = 0; S[i].data = 0; }
    S[0].cur = 1;                       // 0 号单元相当于"头指针"
    for (i = 1; i <= 3; i++) {          // 串起 a b c 三个单元
        S[i].data = 'a' + i - 1;
        S[i].cur = i + 1;
    }
    S[3].cur = 0;                       // 最后一个指向 0 表示结束
    i = S[0].cur;
    while (i != 0) {                    // 沿下标跳转
        printf("%c ", (char) S[i].data);
        i = S[i].cur;
    }
    printf("\n");
}
