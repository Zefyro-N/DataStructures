#include <stdio.h>
void hash_linear_probe() {
    int table[10]; for(int i=0;i<10;i++) table[i]=-1;
    int keys[] = {12, 22, 32, 15};
    printf("--- 哈希表插入 (线性探测) ---\n");
    for(int i=0; i<4; i++) {
        int key = keys[i], addr = key % 10;
        printf("插入 %d, 初始哈希地址: %d", key, addr);
        while(table[addr] != -1) {
            printf(" -> 冲突, 探查下一个位置 %d", (addr+1)%10);
            addr = (addr + 1) % 10;
        }
        table[addr] = key;
        printf("\n  最终存入位置 %d\n", addr);
    }
}
int main() { hash_linear_probe(); return 0; }
