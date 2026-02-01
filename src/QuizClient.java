import java.io.*;
import java.net.*;
import java.util.Scanner;

public class QuizClient
{
    private static final String SERVER_ADDRESS = "localhost";
    private static final int SERVER_PORT = 12345;

    public static void main(String[] args)
    {
        try (Socket socket = new Socket(SERVER_ADDRESS, SERVER_PORT);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
             PrintWriter out = new PrintWriter(socket.getOutputStream(), true);
             Scanner scanner = new Scanner(System.in))
        {

            System.out.println("połączono z serwerem.");

            String line;
            while ((line = in.readLine()) != null)
            {
                if (line.startsWith("WYNIK:"))
                {
                    System.out.println("\n-----------------------------");
                    System.out.println(line);
                    System.out.println("-----------------------------");
                    break;
                }

                if (line.startsWith("KONIEC CZASU"))
                {
                    System.out.println("!!! " + line + " !!!");
                    continue;
                }

                if (line.startsWith("PYTANIE:"))
                {
                    System.out.println("\n" + line.substring(8));

                    while (!(line = in.readLine()).equals("END_MSG"))
                    {
                        System.out.println(line);
                    }

                    System.out.print("Twoja odpowiedź (A/B/C/D) [Masz 30s]: ");

                    if (scanner.hasNextLine())
                    {
                        String answer = scanner.nextLine();
                        out.println(answer);
                    }
                }
                else
                {
                    System.out.println(line);
                    if (line.contains("Podaj swoje imię"))
                    {
                        System.out.print("> ");
                        String name = scanner.nextLine();
                        out.println(name);
                    }
                }
            }

        } catch (UnknownHostException e)
        {
            System.err.println("Nie znaleziono serwera: " + e.getMessage());
        }
        catch (IOException e)
        {
            System.err.println("Błąd wejścia/wyjścia: " + e.getMessage());
        }

        System.out.println("Aplikacja klienta kończy pracę.");
    }
}

