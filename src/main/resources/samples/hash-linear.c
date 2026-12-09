#define HASHSIZE 11
#define NULLKEY -1

typedef struct {
    int key;            // 关键字；NULLKEY 表示这个槽空着
} HashCell;

typedef struct {
    HashCell elem[HASHSIZE];   // 开放地址表
    int      count;            // 已装元素个数
} HashTable;

// 除留余数法
int Hash(int key) {
    return key % HASHSIZE;
}

// 线性探测再散列：冲突就往后挪一格，走到表尾绕回表头（教材 9.3 节）
void InsertHash(HashTable &H, int key) {
    int p = Hash(key);
    int probes = 0;
    while (H.elem[p].key != NULLKEY) {         // 该槽已被占，继续探测
        probes++;
        printf("  冲突：%d 落在 %d，探测到下一个\n", key, p);
        p = (p + 1) % HASHSIZE;                // 线性探测
        if (probes > HASHSIZE) return;         // 表满
    }
    H.elem[p].key = key;
    printf("插入 %d → 槽 %d（探测 %d 次）\n", key, p, probes + 1);
}

int SearchHash(HashTable H, int key) {
    int p = Hash(key);
    while (H.elem[p].key != NULLKEY && H.elem[p].key != key) {
        p = (p + 1) % HASHSIZE;
    }
    if (H.elem[p].key == key) return p;
    return -1;
}

void HashDemo() {
    HashTable H;
    int i;
    for (i = 0; i < HASHSIZE; i++) H.elem[i].key = NULLKEY;
    H.count = 0;
    // 演示用；教材为从输入读入。22 与 33 都与 11 同余，必然冲突
    int keys[8];
    keys[0] = 22; keys[1] = 33; keys[2] = 4; keys[3] = 15;
    keys[4] = 26; keys[5] = 37; keys[6] = 48; keys[7] = 59;
    for (i = 0; i < 8; i++) InsertHash(H, keys[i]);

    printf("散列表：");
    for (i = 0; i < HASHSIZE; i++) {
        if (H.elem[i].key == NULLKEY) printf("[%d]— ", i);
        else printf("[%d]%d ", i, H.elem[i].key);
    }
    printf("\n");
    int p = SearchHash(H, 37);
    printf("查 37 → 槽 %d\n", p);
}
