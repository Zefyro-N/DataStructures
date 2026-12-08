typedef struct QNode {
    ElemType       data;
    struct QNode  *next;
} QNode, *QueuePtr;

typedef struct {
    QueuePtr front;   // 队头指针，指向头结点
    QueuePtr rear;    // 队尾指针，指向最后一个结点
} LinkQueue;

Status EnQueue(LinkQueue &Q, ElemType e) {
    QNode *p = (QNode *)malloc(sizeof(QNode));
    p->data = e; p->next = 0;
    Q.rear->next = p;      // 挂到队尾之后
    Q.rear = p;            // 队尾后移
    return OK;
}

Status DeQueue(LinkQueue &Q, ElemType &e) {
    if (Q.front == Q.rear) return ERROR;
    QNode *p = Q.front->next;
    e = p->data;
    Q.front->next = p->next;
    if (Q.rear == p) Q.rear = Q.front;
    free(p);
    return OK;
}

// 演示：入队 x，再出队一个
void LinkQueueDemo(LinkQueue &Q) {
    EnQueue(Q, 'x');
    ElemType e = 0;
    DeQueue(Q, e);
    printf("dequeue = %c\n", (char) e);
}
