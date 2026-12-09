#include <stdio.h>
#define MAX 5
int queue[MAX];
int front = 0, rear = 0;
void enqueue(int val) {
    if ((rear + 1) % MAX == front) { printf("队列已满，无法入队 %d\n", val); return; }
    queue[rear] = val;
    printf("元素 %d 入队 -> 位置[%d], rear 移至 %d\n", val, rear, (rear + 1) % MAX);
    rear = (rear + 1) % MAX;
}
void dequeue() {
    if (front == rear) { printf("队列为空，无法出队\n"); return; }
    printf("元素 %d 出队 <- 位置[%d], front 移至 %d\n", queue[front], front, (front + 1) % MAX);
    front = (front + 1) % MAX;
}
int main() {
    printf("--- 循环队列测试 (容量 %d) ---\n", MAX - 1);
    enqueue(10); enqueue(20); enqueue(30); enqueue(40);
    enqueue(50);
    dequeue(); dequeue();
    enqueue(60); enqueue(70);
    return 0;
}
