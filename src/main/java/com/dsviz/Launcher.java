/*
 * SPDX-FileCopyrightText: 2026 Zefyro-N
 * SPDX-License-Identifier: MIT
 */
package com.dsviz;

import javafx.application.Application;

/**
 * fat jar 的启动入口。
 *
 * <p><b>为什么必须是一个不继承 {@link Application} 的普通类</b>：
 * 当 JavaFX 以 classpath（而非 module path）方式加载时，JVM 的启动器会检查主类
 * 是否继承 {@code javafx.application.Application}，若不是则直接报
 * "JavaFX runtime components are missing"。把入口放在一个普通类里、再由它去
 * {@code Application.launch(...)}，JavaFX 运行时会正常初始化。
 *
 * <p>这是 maven-shade 打 fat jar 后能双击运行的<b>必要条件</b>。
 */
public final class Launcher {

    static {
        // 实测：某些网络下 JDK 会先走 IPv6 并卡到超时（curl 却正常）。
        // AI 请求是唯一的外网访问，明确偏好 IPv4 更稳；设 DSVIZ_AI_NO_IPV4=1 可关闭这一行为。
        if (System.getenv("DSVIZ_AI_NO_IPV4") == null
                && System.getProperty("java.net.preferIPv4Stack") == null) {
            System.setProperty("java.net.preferIPv4Stack", "true");
        }
    }

    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(MainApp.class, args);
    }
}
