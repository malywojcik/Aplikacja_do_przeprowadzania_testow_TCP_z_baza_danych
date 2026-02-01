import java.io.*;
import java.net.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

public class QuizServer
{
    private static final int PORT = 12345;
    private static final int MAX_USERS = 250;
    private static final int TIME_LIMIT_MS = 30000;

    private static final String DB_ROOT_URL = "jdbc:mysql://localhost:3306/?serverTimezone=UTC";
    private static final String DB_URL = "jdbc:mysql://localhost:3306/quiz_db?serverTimezone=UTC";
    private static final String DB_USER = "root";
    private static final String DB_PASS = "";

    private static final List<Question> questions = new ArrayList<>();

    public static void main(String[] args)
    {
        initializeDatabase();

        loadQuestionsFromDb();

        if (questions.isEmpty())
        {
            System.err.println("BŁĄD: Brak pytań w bazie. Serwer nie może wystartować.");
            return;
        }

        ExecutorService pool = Executors.newFixedThreadPool(MAX_USERS);

        try (ServerSocket serverSocket = new ServerSocket(PORT))
        {
            System.out.println("Serwer uruchomiony na porcie " + PORT);
            System.out.println("Gotowy do przyjmowania studentów...");

            while (true)
            {
                Socket clientSocket = serverSocket.accept();
                pool.execute(new ClientHandler(clientSocket));
            }
        }
        catch (IOException e)
        {
            e.printStackTrace();
        }
        finally
        {
            pool.shutdown();
        }
    }

    private static void initializeDatabase()
    {
        System.out.println("Sprawdzanie struktury bazy danych...");
        try
        {
            try (Connection conn = DriverManager.getConnection(DB_ROOT_URL, DB_USER, DB_PASS);
                 Statement stmt = conn.createStatement())
            {
                stmt.executeUpdate("CREATE DATABASE IF NOT EXISTS quiz_db");
            }

            try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
                 Statement stmt = conn.createStatement())
            {
                String createQuestions = "CREATE TABLE IF NOT EXISTS questions (" +
                        "id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "content TEXT NOT NULL, " +
                        "opt_a VARCHAR(255) NOT NULL, " +
                        "opt_b VARCHAR(255) NOT NULL, " +
                        "opt_c VARCHAR(255) NOT NULL, " +
                        "opt_d VARCHAR(255) NOT NULL, " +
                        "correct_idx INT NOT NULL)";
                stmt.executeUpdate(createQuestions);

                String createResults = "CREATE TABLE IF NOT EXISTS results (" +
                        "id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "student_id VARCHAR(100), " +
                        "score INT, " +
                        "total INT, " +
                        "exam_date DATETIME DEFAULT CURRENT_TIMESTAMP)";
                stmt.executeUpdate(createResults);

                String createLogs = "CREATE TABLE IF NOT EXISTS answer_logs (" +
                        "id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "student_id VARCHAR(100), " +
                        "question_id INT, " +
                        "given_answer VARCHAR(10), " +
                        "is_correct BOOLEAN, " +
                        "log_time DATETIME DEFAULT CURRENT_TIMESTAMP)";
                stmt.executeUpdate(createLogs);

                seedDataIfEmpty(conn);
            }
            System.out.println("Baza danych i tabele są gotowe.");

        }
        catch (SQLException e)
        {
            System.err.println("Błąd inicjalizacji bazy: " + e.getMessage());
            System.err.println("Upewnij się, że MySQL działa i sterownik .jar jest w projekcie.");
        }
    }

    private static void seedDataIfEmpty(Connection conn) throws SQLException
    {
        try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM questions"))
        {
            if (rs.next() && rs.getInt(1) == 0)
            {
                System.out.println("Tabela pytań pusta. Dodawanie pytań przykładowych...");
                String sql = "INSERT INTO questions (content, opt_a, opt_b, opt_c, opt_d, correct_idx) VALUES (?,?,?,?,?,?)";
                try (PreparedStatement ps = conn.prepareStatement(sql))
                {
                    // Indeks 1 to '80' (liczymy 0,1,2,3)
                    // Pytanie 1
                    ps.setString(1, "Jaki jest domyślny port HTTP?");
                    ps.setString(2, "21");
                    ps.setString(3, "80");
                    ps.setString(4, "443");
                    ps.setString(5, "8080");
                    ps.setInt(6, 1);
                    ps.addBatch();

                    // Pytanie 2
                    ps.setString(1, "Który protokół jest bezpołączeniowy?");
                    ps.setString(2, "TCP");
                    ps.setString(3, "FTP");
                    ps.setString(4, "UDP");
                    ps.setString(5, "SMTP");
                    ps.setInt(6, 2);
                    ps.addBatch();

                    // Pytanie 3
                    ps.setString(1, "Co oznacza skrót JVM?");
                    ps.setString(2, "Java Virtual Machine");
                    ps.setString(3, "Java Variable Manager");
                    ps.setString(4, "Just Very Much");
                    ps.setString(5, "Join View Model");
                    ps.setInt(6, 0);
                    ps.addBatch();

                    ps.executeBatch();
                    System.out.println("Dodano 3 przykładowe pytania.");
                }
            }
        }
    }

    private static void loadQuestionsFromDb()
    {
        questions.clear();
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM questions"))
        {
            while (rs.next())
            {
                questions.add(new Question(
                        rs.getInt("id"),
                        rs.getString("content"),
                        new String[]
                        {
                                rs.getString("opt_a"),
                                rs.getString("opt_b"),
                                rs.getString("opt_c"),
                                rs.getString("opt_d")
                        },
                        rs.getInt("correct_idx")
                ));
            }
            System.out.println("Wczytano " + questions.size() + " pytań z MySQL.");

        }
        catch (SQLException e)
        {
            System.err.println("Błąd SQL podczas wczytywania pytań: " + e.getMessage());
        }
    }

    private static void logStudentAnswerToDb(String studentId, int questionId, String answer, boolean isCorrect)
    {
        String sql = "INSERT INTO answer_logs (student_id, question_id, given_answer, is_correct, log_time) VALUES (?, ?, ?, ?, NOW())";
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, studentId);
            ps.setInt(2, questionId);
            ps.setString(3, answer);
            ps.setBoolean(4, isCorrect);
            ps.executeUpdate();
        }
        catch (SQLException e)
        {
            System.err.println("Błąd zapisu logu: " + e.getMessage());
        }
    }

    private static void saveResultToDb(String studentId, int score, int total)
    {
        String sql = "INSERT INTO results (student_id, score, total, exam_date) VALUES (?, ?, ?, NOW())";
        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
             PreparedStatement ps = conn.prepareStatement(sql))
        {
            ps.setString(1, studentId);
            ps.setInt(2, score);
            ps.setInt(3, total);
            ps.executeUpdate();
            System.out.println("Zapisano wynik w bazie dla: " + studentId);
        }
        catch (SQLException e)
        {
            System.err.println("Błąd zapisu wyniku: " + e.getMessage());
        }
    }

    private static class ClientHandler implements Runnable
    {
        private final Socket socket;

        public ClientHandler(Socket socket)
        {
            this.socket = socket;
        }

        @Override
        public void run()
        {
            try (
                    BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                    PrintWriter out = new PrintWriter(socket.getOutputStream(), true)
            )
            {
                out.println("Witaj! Podaj swoje imię i nazwisko (lub nr indeksu):");
                String studentId = in.readLine();
                if (studentId == null) return;

                System.out.println("Student dołączył: " + studentId);
                int score = 0;

                socket.setSoTimeout(0);

                for (Question q : questions)
                {
                    out.println("PYTANIE:" + q.getContent());
                    out.println("A) " + q.getOptions()[0]);
                    out.println("B) " + q.getOptions()[1]);
                    out.println("C) " + q.getOptions()[2]);
                    out.println("D) " + q.getOptions()[3]);
                    out.println("END_MSG");

                    long startTime = System.currentTimeMillis();
                    String answer = in.readLine();
                    long duration = System.currentTimeMillis() - startTime;

                    if (answer == null) break;

                    boolean isCorrect = false;

                    if (duration > TIME_LIMIT_MS)
                    {
                        out.println("KONIEC CZASU! Pytanie niezaliczone.");
                        answer = "PO_CZASIE (" + answer + ")";
                    }
                    else
                    {
                        int answerIndex = -1;
                        switch (answer.toUpperCase().trim())
                        {
                            case "A": answerIndex = 0; break;
                            case "B": answerIndex = 1; break;
                            case "C": answerIndex = 2; break;
                            case "D": answerIndex = 3; break;
                        }

                        if (answerIndex == q.getCorrectOptionIndex())
                        {
                            score++;
                            isCorrect = true;
                        }
                    }
                    logStudentAnswerToDb(studentId, q.getId(), answer, isCorrect);
                }

                out.println("WYNIK: Twój wynik to " + score + "/" + questions.size());
                saveResultToDb(studentId, score, questions.size());

            }
            catch (IOException e)
            {
                System.err.println("Błąd klienta: " + e.getMessage());
            }
            finally
            {
                try
                {
                    socket.close();
                }
                catch (IOException e) {}
            }
        }
    }

    private static class Question
    {
        private final int id;
        private final String content;
        private final String[] options;
        private final int correctOptionIndex;

        public Question(int id, String content, String[] options, int correctOptionIndex)
        {
            this.id = id;
            this.content = content;
            this.options = options;
            this.correctOptionIndex = correctOptionIndex;
        }

        public int getId()
        {
            return id;
        }
        public String getContent()
        {
            return content;
        }
        public String[] getOptions()
        {
            return options;
        }
        public int getCorrectOptionIndex()
        {
            return correctOptionIndex;
        }
    }
}