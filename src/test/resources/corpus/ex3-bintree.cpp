#include <stdio.h>
#include <stdlib.h>

#define MAX 100

typedef struct BNode
{
	char data;
	struct BNode *lchild;
	struct BNode *rchild;
} BinTree;

BinTree *cre_tree(char *str, int *pos);
void preorder(BinTree *t);
void inorder(BinTree *t);
void postorder(BinTree *t);
void preorder_nr(BinTree *t);
void inorder_nr(BinTree *t);
void postorder_nr(BinTree *t);
int leafs(BinTree *t);
int treedeep(BinTree *t);

BinTree *cre_tree(char *str, int *pos)
{
	BinTree *p;
	char ch;

	ch = str[*pos];
	if (ch == '\0')
		return NULL;
	(*pos)++;
	if (ch == '#')
		return NULL;
	p = (BinTree *)malloc(sizeof(BinTree));
	p->data = ch;
	p->lchild = cre_tree(str, pos);
	p->rchild = cre_tree(str, pos);
	return p;
}

void preorder(BinTree *t)
{
	if (t != NULL)
	{
		printf("%c ", t->data);
		preorder(t->lchild);
		preorder(t->rchild);
	}
}

void inorder(BinTree *t)
{
	if (t != NULL)
	{
		inorder(t->lchild);
		printf("%c ", t->data);
		inorder(t->rchild);
	}
}

void postorder(BinTree *t)
{
	if (t != NULL)
	{
		postorder(t->lchild);
		postorder(t->rchild);
		printf("%c ", t->data);
	}
}

void preorder_nr(BinTree *t)
{
	BinTree *stack[MAX];
	int top = 0;

	if (t != NULL)
	{
		stack[top] = t;
		top++;
	}
	while (top > 0)
	{
		top--;
		t = stack[top];
		printf("%c ", t->data);
		if (t->rchild != NULL)
		{
			stack[top] = t->rchild;
			top++;
		}
		if (t->lchild != NULL)
		{
			stack[top] = t->lchild;
			top++;
		}
	}
}

void inorder_nr(BinTree *t)
{
	BinTree *stack[MAX];
	int top = 0;

	while (t != NULL || top > 0)
	{
		while (t != NULL)
		{
			stack[top] = t;
			top++;
			t = t->lchild;
		}
		if (top > 0)
		{
			top--;
			t = stack[top];
			printf("%c ", t->data);
			t = t->rchild;
		}
	}
}

void postorder_nr(BinTree *t)
{
	BinTree *stack[MAX];
	BinTree *prev = NULL;
	int top = 0;

	while (t != NULL || top > 0)
	{
		while (t != NULL)
		{
			stack[top] = t;
			top++;
			t = t->lchild;
		}
		t = stack[top - 1];
		if (t->rchild != NULL && t->rchild != prev)
		{
			t = t->rchild;
		}
		else
		{
			printf("%c ", t->data);
			prev = t;
			top--;
			t = NULL;
		}
	}
}

int leafs(BinTree *t)
{
	if (t == NULL)
		return 0;
	if (t->lchild == NULL && t->rchild == NULL)
		return 1;
	return leafs(t->lchild) + leafs(t->rchild);
}

int treedeep(BinTree *t)
{
	int ldeep, rdeep;

	if (t == NULL)
		return 0;
	ldeep = treedeep(t->lchild);
	rdeep = treedeep(t->rchild);
	if (ldeep > rdeep)
		return ldeep + 1;
	else
		return rdeep + 1;
}

int main()
{
	char str[MAX];
	BinTree *root;
	int pos = 0;

	printf("请输入二叉树的先序扩展序列(空指针用#表示):\n");
	scanf("%s", str);

	root = cre_tree(str, &pos);
	printf("\n二叉树创建完成, 输入序列为: %s\n", str);

	printf("\n[递归] 先序遍历: ");
	preorder(root);
	printf("\n[递归] 中序遍历: ");
	inorder(root);
	printf("\n[递归] 后序遍历: ");
	postorder(root);
	printf("\n");

	printf("\n[非递归] 先序遍历: ");
	preorder_nr(root);
	printf("\n[非递归] 中序遍历: ");
	inorder_nr(root);
	printf("\n[非递归] 后序遍历: ");
	postorder_nr(root);
	printf("\n");

	printf("\n叶子数为: %d\n", leafs(root));
	printf("树的深度为: %d\n\n", treedeep(root));

	return 0;
}
