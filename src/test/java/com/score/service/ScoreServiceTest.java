package com.score.service;

import com.score.entity.Score;
import com.score.entity.SubjectStat;
import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * ScoreService 单元测试。
 * <p>
 * 为什么只测 Service 这一层：项目里真正承载业务规则的只有它（分数范围、科目长度、
 * 平均分与及格率怎么算），Servlet 做参数搬运、DAO 做存取，逻辑都很薄。
 * 把这一层的每种输入都钉死，规则改坏了跑一次 mvn test 就能发现，
 * 不用启动 Tomcat、不用连数据库。
 * </p>
 * <p>
 * 用例编号与 docs/测试/测试用例与报告.md 中的 TC-SAVE、TC-STAT 系列对应，
 * 但这里是直接调用方法，比发 HTTP 请求更快也更准。
 * </p>
 *
 * @author 课程设计
 */
public class ScoreServiceTest {

    /** 被测对象 */
    private final ScoreService service = new ScoreService();

    /**
     * 构造一条成绩明细，只填测试需要用到的字段。
     *
     * @param subject 科目
     * @param score   分数
     * @return 成绩对象
     */
    private Score score(String subject, double value) {
        Score s = new Score();
        s.setSubject(subject);
        s.setScore(value);
        s.setExamDate(LocalDate.of(2026, 12, 20));
        return s;
    }

    // ==========================================================
    // 一、分数范围规则 checkScoreRange
    // ==========================================================

    /** 负数不合法，提示里要带上具体数值，方便用户知道自己填了什么 */
    @Test
    public void 分数小于零应被拒绝() {
        String msg = service.checkScoreRange(-0.01);
        assertNotNull(msg);
        assertTrue(msg.contains("-0.01"));
    }

    /** 下边界 0 分合法 */
    @Test
    public void 分数等于零应通过() {
        assertNull(service.checkScoreRange(0.0));
    }

    /** 上边界 100 分合法，边界值是最容易写错的地方 */
    @Test
    public void 分数等于一百应通过() {
        assertNull(service.checkScoreRange(100.0));
    }

    /** 超过 100 不合法，且提示文案要和接口文档一致 */
    @Test
    public void 分数超过一百应被拒绝且文案与文档一致() {
        String msg = service.checkScoreRange(101.0);
        assertEquals("分数必须在 0 ~ 100 之间，当前为 101.0。", msg);
    }

    /** 小数在区间内合法，例如 59.5 分 */
    @Test
    public void 区间内的小数应通过() {
        assertNull(service.checkScoreRange(59.5));
    }

    // ==========================================================
    // 二、科目名称规则 checkSubject
    // ==========================================================

    /** 科目为 null 不合法 */
    @Test
    public void 科目为null应被拒绝() {
        assertEquals("科目名称不能为空。", service.checkSubject(null));
    }

    /** 空字符串不合法 */
    @Test
    public void 科目为空串应被拒绝() {
        assertEquals("科目名称不能为空。", service.checkSubject(""));
    }

    /** 只输入空格也不合法：trim 之后是空的 */
    @Test
    public void 科目全为空格应被拒绝() {
        assertEquals("科目名称不能为空。", service.checkSubject("   "));
    }

    /** 恰好 100 个字符是合法的（与数据库 varchar(100) 对齐） */
    @Test
    public void 科目恰好一百字符应通过() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            sb.append('课');
        }
        assertNull(service.checkSubject(sb.toString()));
    }

    /** 101 个字符不合法 */
    @Test
    public void 科目超过一百字符应被拒绝() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 101; i++) {
            sb.append('课');
        }
        assertEquals("科目名称不能超过 100 个字符。", service.checkSubject(sb.toString()));
    }

    /** 带首尾空格的正常科目应当通过：长度按 trim 之后算 */
    @Test
    public void 科目首尾带空格应通过() {
        assertNull(service.checkSubject("  Java程序设计  "));
    }

    // ==========================================================
    // 三、按科目统计 buildSubjectStats
    // ==========================================================

    /** 空列表不应抛异常，返回空结果 */
    @Test
    public void 没有成绩时统计结果为空() {
        List<SubjectStat> stats = service.buildSubjectStats(new ArrayList<Score>());
        assertEquals(0, stats.size());
    }

    /** 单科目三条成绩：平均分、及格人数、及格率、最高分、最低分都要对 */
    @Test
    public void 单科目统计的各项指标应正确() {
        List<Score> scores = new ArrayList<>();
        scores.add(score("Java程序设计", 90.0));
        scores.add(score("Java程序设计", 70.0));
        scores.add(score("Java程序设计", 50.0));

        List<SubjectStat> stats = service.buildSubjectStats(scores);
        assertEquals(1, stats.size());

        SubjectStat stat = stats.get(0);
        assertEquals("Java程序设计", stat.getSubject());
        assertEquals(3, stat.getCount());
        // 210 / 3 = 70
        assertEquals(70.0, stat.getAverage(), 0.001);
        // 90 和 70 及格，50 不及格
        assertEquals(2, stat.getPassCount());
        // 2 / 3 = 66.666...，保留两位是 66.67
        assertEquals(66.67, stat.getPassRate(), 0.001);
        assertEquals(90.0, stat.getMaxScore(), 0.001);
        assertEquals(50.0, stat.getMinScore(), 0.001);
    }

    /** 多科目要分开统计，行顺序按科目首次出现的顺序 */
    @Test
    public void 多科目应分别统计且顺序稳定() {
        List<Score> scores = new ArrayList<>();
        scores.add(score("数据库原理", 80.0));
        scores.add(score("Java程序设计", 90.0));
        scores.add(score("数据库原理", 55.0));

        List<SubjectStat> stats = service.buildSubjectStats(scores);
        assertEquals(2, stats.size());
        assertEquals("数据库原理", stats.get(0).getSubject());
        assertEquals("Java程序设计", stats.get(1).getSubject());
        assertEquals(2, stats.get(0).getCount());
        // (80 + 55) / 2 = 67.5
        assertEquals(67.5, stats.get(0).getAverage(), 0.001);
        // 只有 80 及格
        assertEquals(50.0, stats.get(0).getPassRate(), 0.001);
    }

    /** 60 分算及格，59.99 不算：及格线边界 */
    @Test
    public void 及格线边界六十算及格五十九点九九不算() {
        List<Score> scores = new ArrayList<>();
        scores.add(score("操作系统", 60.0));
        scores.add(score("操作系统", 59.99));
        scores.add(score("操作系统", 60.0));

        SubjectStat stat = service.buildSubjectStats(scores).get(0);
        assertEquals(2, stat.getPassCount());
        assertEquals(66.67, stat.getPassRate(), 0.001);
    }

    /** 科目为空时归入"未命名科目"，不能让整页统计炸掉 */
    @Test
    public void 空科目归入未命名科目() {
        List<Score> scores = new ArrayList<>();
        scores.add(score(null, 66.0));

        List<SubjectStat> stats = service.buildSubjectStats(scores);
        assertEquals(1, stats.size());
        assertEquals("未命名科目", stats.get(0).getSubject());
    }

    // ==========================================================
    // 四、及格条数与个人汇总
    // ==========================================================

    /** 统计及格条数 */
    @Test
    public void 及格条数统计应正确() {
        List<Score> scores = new ArrayList<>();
        scores.add(score("A", 100.0));
        scores.add(score("A", 60.0));
        scores.add(score("A", 0.0));

        assertEquals(2, service.countPass(scores));
    }

    /** 空列表的及格条数为 0 */
    @Test
    public void 没有成绩时及格条数为零() {
        assertEquals(0, service.countPass(new ArrayList<Score>()));
    }

    /** 个人汇总返回四个数：条数、及格数、平均分、及格率 */
    @Test
    public void 学生个人汇总应正确() {
        List<Score> scores = new ArrayList<>();
        scores.add(score("Java程序设计", 95.0));
        scores.add(score("数据库原理", 85.0));
        scores.add(score("操作系统", 45.0));

        double[] result = service.summarize(scores);
        assertEquals(4, result.length);
        assertEquals(3.0, result[0], 0.001);
        assertEquals(2.0, result[1], 0.001);
        // 225 / 3 = 75
        assertEquals(75.0, result[2], 0.001);
        // 2 / 3 = 66.67
        assertEquals(66.67, result[3], 0.001);
    }

    /** 没有任何成绩时汇总全为 0，避免除以 0 得到 NaN 显示到页面上 */
    @Test
    public void 没有成绩时个人汇总全为零而不是NaN() {
        double[] result = service.summarize(new ArrayList<Score>());
        assertEquals(0.0, result[0], 0.001);
        assertEquals(0.0, result[1], 0.001);
        assertEquals(0.0, result[2], 0.001);
        assertEquals(0.0, result[3], 0.001);
    }
}