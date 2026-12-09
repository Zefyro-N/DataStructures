#define HASHSIZE 7

typedef struct HNode {
    int            key;
    struct HNode  *next;        // 同一个槽里的下一个元素
} HNode, *HLink;

typedef struct {
    HLink elem[HASHSIZE];       // elem[i] 是第 i 个槽的链头（空链就是 0）
    int   count;
} HashTable;

int Hash(int key) {
    return key % HASHSIZE;
}

// 链地址法插入：头插到对应槽的链上（教材 9.3 节的拉链法）
void InsertHash(HashTable &H, int key) {
    int p = Hash(key);
    HNode *s = (HNode *)malloc(sizeof(HNode));
    s->key = key;
    s->next = H.elem[p];             // ① 新结点指向原来这条链的表头
    H.elem[p] = s;                   // ② 槽指向新结点
    H.count++;
    printf("插入 %d → 槽 %d\n", key, p);
}

HLink SearchHash(HashTable H, int key) {
    int p = Hash(key);
    HLink q = H.elem[p];
    while (q != 0 && q->key != key) q = q->next;
    return q;
}

void ChainDemo() {
    HashTable H;
    int i;
    for (i = 0; i < HASHSIZE; i++) H.elem[i] = 0;
    H.count = 0;
    // 演示用；教材为从输入读入。8 与 15 同余、22 与 1 同余，用来制造冲突
    int keys[8];
    keys[0] = 8; keys[1] = 15; keys[2] = 22; keys[3] = 1;
    keys[4] = 3; keys[5] = 10; keys[6] = 17; keys[7] = 24;
    for (i = 0; i < 8; i++) InsertHash(H, keys[i]);

    printf("散列表（槽: 链）：\n");
    HLink q;
    for (i = 0; i < HASHSIZE; i++) {
        printf("  [%d]: ", i);
        q = H.elem[i];
        while (q != 0) { printf("%d → ", q->key); q = q->next; }
        printf("NULL\n");
    }
    q = SearchHash(H, 22);
    if (q != 0) printf("查 22 → 命中\n");
    else printf("查 22 → 未命中\n");
}
