/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.dsviz.core.event;

/** 事件类型（DESIGN §7.2）。 */
public enum Kind {
    /** 执行一条语句 */
    STMT,
    /** 进入函数 */
    CALL,
    /** 从函数返回 */
    RETURN,
    /** malloc 成功 */
    ALLOC,
    /** free */
    FREE,
    /** 一次比较（为 P3 排序/查找预留） */
    COMPARE,
    /** 一次交换（为 P3 预留） */
    SWAP,
    /** 一次访问（为 P2/P3 预留） */
    VISIT,
    /** 系统调用（printf 等） */
    SYSCALL,
    /** 运行期出错并中止 */
    ERROR
}
