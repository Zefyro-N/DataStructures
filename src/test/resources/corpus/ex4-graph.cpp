#include <stdio.h>
#include <stdlib.h>

#define MaxVerNum 100

typedef enum { False, True } boolean;

typedef struct node
{
	int adjvex;
	char Info;
	struct node *next;
} EdgeNode;

typedef struct vnode
{
	char vertex;
	EdgeNode *firstedge;
} VertexNode;

typedef struct
{
	VertexNode adjlist[MaxVerNum];
	int n, e;
} ALGraph;

boolean visited[MaxVerNum];

void CreateALGraph(ALGraph *G);
void ShowALGraph(ALGraph *G);
int FirstAdjVertex(ALGraph *G, int v);
int NextAdjVertex(ALGraph *G, int vi, int vj);
void DFS(ALGraph *G, int v);
void DFSTraverse(ALGraph *G);
void BFS(ALGraph *G, int v);
void BFSTraverse(ALGraph *G);

void CreateALGraph(ALGraph *G)
{
	int i, j, k;
	EdgeNode *p;

	printf("请输入顶点数和边数: ");
	scanf("%d %d", &G->n, &G->e);
	getchar();

	for (i = 0; i < G->n; i++)
	{
		printf("请输入第 %d 个顶点的信息: ", i + 1);
		scanf("%c", &G->adjlist[i].vertex);
		getchar();
		G->adjlist[i].firstedge = NULL;
	}

	for (k = 0; k < G->e; k++)
	{
		printf("请输入第 %d 条边的两个顶点序号: ", k + 1);
		scanf("%d %d", &i, &j);

		p = (EdgeNode *)malloc(sizeof(EdgeNode));
		p->adjvex = j;
		p->next = G->adjlist[i].firstedge;
		G->adjlist[i].firstedge = p;

		p = (EdgeNode *)malloc(sizeof(EdgeNode));
		p->adjvex = i;
		p->next = G->adjlist[j].firstedge;
		G->adjlist[j].firstedge = p;
	}
}

void ShowALGraph(ALGraph *G)
{
	int i;
	EdgeNode *p;

	printf("\n图已成功创建, 对应的邻接表如下:\n");
	for (i = 0; i < G->n; i++)
	{
		printf("%c", G->adjlist[i].vertex);
		p = G->adjlist[i].firstedge;
		while (p != NULL)
		{
			printf(" -> [%c]", G->adjlist[p->adjvex].vertex);
			p = p->next;
		}
		printf(" -> NULL\n");
	}
	printf("顶点数: %d, 边数: %d\n", G->n, G->e);
}

int FirstAdjVertex(ALGraph *G, int v)
{
	if (G->adjlist[v].firstedge != NULL)
		return (G->adjlist[v].firstedge)->adjvex;
	else
		return -1;
}

int NextAdjVertex(ALGraph *G, int vi, int vj)
{
	EdgeNode *p;

	p = G->adjlist[vi].firstedge;
	while (p != NULL && p->adjvex != vj)
		p = p->next;
	if (p != NULL && p->next != NULL)
		return p->next->adjvex;
	else
		return -1;
}

void DFS(ALGraph *G, int v)
{
	int w;

	printf("%c ", G->adjlist[v].vertex);
	visited[v] = True;
	for (w = FirstAdjVertex(G, v); w != -1; w = NextAdjVertex(G, v, w))
	{
		if (!visited[w])
			DFS(G, w);
	}
}

void DFSTraverse(ALGraph *G)
{
	int v;

	for (v = 0; v < G->n; v++)
		visited[v] = False;
	for (v = 0; v < G->n; v++)
	{
		if (!visited[v])
			DFS(G, v);
	}
}

void BFS(ALGraph *G, int v)
{
	int queue[MaxVerNum];
	int front = 0, rear = 0;
	int u, w;

	printf("%c ", G->adjlist[v].vertex);
	visited[v] = True;
	queue[rear] = v;
	rear++;

	while (front < rear)
	{
		u = queue[front];
		front++;
		for (w = FirstAdjVertex(G, u); w != -1; w = NextAdjVertex(G, u, w))
		{
			if (!visited[w])
			{
				printf("%c ", G->adjlist[w].vertex);
				visited[w] = True;
				queue[rear] = w;
				rear++;
			}
		}
	}
}

void BFSTraverse(ALGraph *G)
{
	int v;

	for (v = 0; v < G->n; v++)
		visited[v] = False;
	for (v = 0; v < G->n; v++)
	{
		if (!visited[v])
			BFS(G, v);
	}
}

int main()
{
	ALGraph G;

	CreateALGraph(&G);
	ShowALGraph(&G);

	printf("\n深度优先遍历序列(DFS): ");
	DFSTraverse(&G);
	printf("\n");

	printf("广度优先遍历序列(BFS): ");
	BFSTraverse(&G);
	printf("\n\n");

	return 0;
}
