// 顺序存储：完全二叉树按层序放进一维数组，结点 T[i] 的孩子是 T[2i]、T[2i+1]
void Demo() {
    ElemType t[8];                       // t[1..7] 有效，t[0] 不用
    int i;
    for (i = 1; i <= 7; i++) t[i] = 'A' + i - 1;
    for (i = 1; i <= 7; i++)
        printf("T[%d]=%c ", i, (char) t[i]);
    printf("\n");
    printf("T[2] 的左孩子是 T[%d]\n", 2 * 2);
}
