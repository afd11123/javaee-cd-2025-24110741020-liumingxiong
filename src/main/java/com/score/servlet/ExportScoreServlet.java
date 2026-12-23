package com.score.servlet;

import com.score.dao.ScoreDao;
import com.score.entity.Score;
import com.score.entity.User;
import com.score.filter.AuthFilter;
import com.score.util.AppLogger;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.io.PrintWriter;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 成绩导出 Servlet，映射路径 /teacher/export。
 * <p>
 * 作用：把全部成绩明细导出成 CSV，用 Excel 或 WPS 双击就能打开。
 * 老师期末要把成绩交给教务、或者自己留个备份时用得上，
 * 比在网页上一条条复制实用。
 * </p>
 * <p>
 * 三个实现要点：
 * <ol>
 *     <li><b>带 BOM</b>：UTF-8 前面写 EF BB BF，否则 Excel 按 GBK 解码，
 *         中文科目名会变成乱码。这是导出功能最常见的坑。</li>
 *     <li><b>字段转义</b>：内容里有逗号、引号、换行时，整段用双引号包起来，
 *         内部的双引号写成两个，否则列会错位。</li>
 *     <li><b>一次查完再写</b>：CSV 是流式输出，一旦开始写响应体就没法再改状态码，
 *         所以先把数据查完，查失败还能正常走错误页。</li>
 * </ol>
 * </p>
 *
 * @author 课程设计
 */
public class ExportScoreServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    /** 数据访问对象 */
    private final ScoreDao scoreDao = new ScoreDao();

    /** 文件名里的日期格式 */
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    /**
     * GET 请求：生成并下载 CSV。
     *
     * @param req  请求
     * @param resp 响应
     */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        // 双保险：AuthFilter 已按 /teacher 前缀拦过，这里再确认一次身份
        HttpSession session = req.getSession(false);
        User loginUser = (User) (session == null ? null : session.getAttribute(AuthFilter.LOGIN_USER));
        if (loginUser == null || !loginUser.isTeacher()) {
            resp.sendRedirect(req.getContextPath() + "/login.jsp?expired=1");
            return;
        }

        // 1. 先把数据查完，避免写了一半响应体再出错
        List<Score> scores;
        try {
            scores = scoreDao.findAll();
        } catch (SQLException e) {
            getServletContext().log("导出成绩失败", e);
            AppLogger.error("导出成绩失败", e);
            resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            req.setAttribute("errorCode", HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            req.setAttribute("errorMessage", "导出失败：查询成绩时连不上数据库。");
            req.setAttribute("errorHint", "请确认 MySQL 已启动后重试。");
            req.getRequestDispatcher("/error.jsp").forward(req, resp);
            return;
        }

        // 2. 设置下载响应头。文件名用英文，避免部分浏览器对中文文件名编码不一致
        String fileName = "scores-" + LocalDate.now().format(FILE_DATE) + ".csv";
        resp.setContentType("text/csv;charset=UTF-8");
        resp.setHeader("Content-Disposition", "attachment; filename=\"" + fileName + "\"");

        // 3. 写内容：先写 BOM，再写表头，最后逐行写明细
        PrintWriter out = resp.getWriter();
        out.write('\uFEFF');
        out.write("编号,学生姓名,科目,分数,考试日期,是否及格\r\n");
        for (Score score : scores) {
            out.write(String.valueOf(score.getId()));
            out.write(",");
            out.write(escape(score.getStudentName()));
            out.write(",");
            out.write(escape(score.getSubject()));
            out.write(",");
            out.write(score.getScoreText());
            out.write(",");
            out.write(score.getExamDate() == null ? "" : score.getExamDate().toString());
            out.write(",");
            out.write(score.isPass() ? "及格" : "不及格");
            out.write("\r\n");
        }
        out.flush();
    }

    /**
     * CSV 字段转义：含逗号、双引号、换行时用双引号包裹，内部引号翻倍。
     *
     * @param value 原始文本，可为 null
     * @return 可直接写入 CSV 的文本
     */
    private String escape(String value) {
        if (value == null) {
            return "";
        }
        boolean needQuote = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needQuote) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}