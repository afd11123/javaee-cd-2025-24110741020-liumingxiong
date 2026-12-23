package com.score.util;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 轻量文件日志工具。
 * <p>
 * 为什么需要它：项目原先用 Servlet 自带的 {@code log()} 记录异常，那是写到
 * Tomcat 的 catalina.out。问题在于控制台窗口一关、或者容器被重启覆盖，报错就没了，
 * 事后想查"昨天下午那条保存失败的 SQL 到底报了什么"只能靠回忆。
 * </p>
 * <p>
 * 这里把异常按行追加到 {@code ${catalina.base}/logs/score-management.log}，
 * 每行带时间与级别，异常另外附完整堆栈。不引入 log4j / slf4j，
 * 是为了不增加项目依赖——课程设计要求看清楚每一层的实现，一个几十行的工具类
 * 比配置一套日志框架更容易讲明白。
 * </p>
 * <p>
 * 设计上的三条约束：
 * <ol>
 *     <li>写日志失败绝不能影响业务：所有异常在此内部吞掉，不向上抛；</li>
 *     <li>多线程安全：写文件加锁，避免多条堆栈交叉污染；</li>
 *     <li>不打印数据库密码等敏感信息：调用方只传业务描述，不传配置内容。</li>
 * </ol>
 * </p>
 *
 * @author 课程设计
 */
public final class AppLogger {

    /** 日志文件名，固定放在 logs 目录下 */
    private static final String FILE_NAME = "score-management.log";

    /** 时间格式：到秒，便于和浏览器里的操作时间对得上 */
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 写文件时用的锁对象，保证多线程下一条日志完整写完再写下一条 */
    private static final Object LOCK = new Object();

    /** 工具类禁止实例化 */
    private AppLogger() {
    }

    /**
     * 记录一条错误日志（附异常堆栈）。
     *
     * @param message 业务描述，例如"保存成绩失败"
     * @param error   异常对象，可为 null
     */
    public static void error(String message, Throwable error) {
        write("ERROR", message, error);
    }

    /**
     * 记录一条普通日志。
     *
     * @param message 日志内容
     */
    public static void info(String message) {
        write("INFO", message, null);
    }

    /**
     * 真正执行写文件的地方。
     *
     * @param level   级别：ERROR / INFO
     * @param message 内容
     * @param error   异常，可为 null
     */
    private static void write(String level, String message, Throwable error) {
        String line = FORMATTER.format(LocalDateTime.now())
                + " [" + level + "] "
                + message
                + System.lineSeparator();
        if (error != null) {
            line = line + stackTraceOf(error) + System.lineSeparator();
        }
        synchronized (LOCK) {
            FileOutputStream out = null;
            Writer writer = null;
            try {
                File dir = resolveLogDir();
                if (!dir.exists() && !dir.mkdirs()) {
                    // 目录建不出来（例如没有写权限），直接放弃本次记录
                    return;
                }
                out = new FileOutputStream(new File(dir, FILE_NAME), true);
                writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
                writer.write(line);
                writer.flush();
            } catch (Exception ignored) {
                // 日志写不进去不能影响业务，这里刻意吞掉
            } finally {
                closeQuietly(writer);
                closeQuietly(out);
            }
        }
    }

    /**
     * 决定日志目录：优先放在 Tomcat 的 logs 下，独立运行时退回当前工作目录下的 logs。
     *
     * @return 日志目录
     */
    private static File resolveLogDir() {
        String base = System.getProperty("catalina.base");
        if (base == null || base.trim().isEmpty()) {
            base = System.getProperty("user.dir");
        }
        return new File(base, "logs");
    }

    /**
     * 把异常转成字符串（含完整堆栈）。
     *
     * @param error 异常
     * @return 堆栈文本
     */
    private static String stackTraceOf(Throwable error) {
        StringWriter buffer = new StringWriter();
        PrintWriter printer = new PrintWriter(buffer);
        error.printStackTrace(printer);
        printer.flush();
        return buffer.toString();
    }

    /**
     * 静默关闭，关闭失败不影响主流程。
     *
     * @param closeable 资源
     */
    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {
                // 忽略
            }
        }
    }
}