import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

public class RegulationSHOTicker {
    public void findSHOTickers() {
        // 1. 분석 기간 (데이터가 확실히 존재하는 구간으로 설정)
        LocalDate startDate = LocalDate.of(2026, 4, 20);
        LocalDate endDate = LocalDate.of(2026, 5, 5);

        // 심볼별 연속 등재 일수를 저장할 저장소
        Map<String, Integer> continuousDaysMap = new HashMap<>();

        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyyMMdd");

        System.out.println("분석 시작: " + startDate + " ~ " + endDate);

        for (LocalDate date = startDate; !date.isAfter(endDate); date = date.plusDays(1)) {
            // 주말은 나스닥 데이터가 없으므로 건너뜀
            if (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
                continue;
            }

            String dateStr = date.format(formatter);
            String url = "https://www.nasdaqtrader.com/dynamic/symdir/regsho/nasdaqth" + dateStr + ".txt";

            try {
                HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).GET().build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() == 200) {
                    String body = response.body();

                    // [핵심] 복잡한 필터 다 버리고 '심볼'만 정확히 추출
                    Set<String> currentDaySymbols = Arrays.stream(body.split("\n"))
                            .map(String::trim)
                            .filter(line -> line.contains("|") && !line.startsWith("Symbol"))
                            .map(line -> line.split("\\|"))
                            .filter(parts -> parts.length >= 2)
                            .filter(parts -> {
                                String name = parts[1].toUpperCase();
                                // MSTX, PLTZ 같은 놈들을 걸러내는 핀포인트 필터
                                // 이름에 아래 단어들이 하나라도 있으면 버림
                                return !(name.contains("ETF") ||
                                        name.contains("DAILY") ||
                                        name.contains("2X") ||
                                        name.contains("3X") ||
                                        name.contains("1.75X") ||
                                        name.contains("LEVERAGED"));
                            })
                            .map(parts -> parts[0].trim())
                            .filter(symbol -> !symbol.isEmpty() && symbol.length() <= 6)
                            .collect(Collectors.toSet());
                    if(currentDaySymbols.size() == 0) continue;
                    // [형님의 조건] 연속으로 등재되어 있지 않으면 0으로 초기화
                    // 오늘 리스트에 없는 기존 심볼들은 맵에서 가차없이 삭제
                    continuousDaysMap.keySet().removeIf(existingSymbol -> !currentDaySymbols.contains(existingSymbol));

                    // 오늘 리스트에 있는 심볼들은 일수 +1 (새로 들어왔으면 1부터 시작)
                    for (String symbol : currentDaySymbols) {
                        continuousDaysMap.put(symbol, continuousDaysMap.getOrDefault(symbol, 0) + 1);
                    }

                    System.out.println(dateStr + " -> 처리 완료 (등재 종목: " + currentDaySymbols.size() + "개)");
                }

            } catch (Exception e) {
                // 네트워크 오류 등으로 하루 빼먹어도 기존 카운트가 날아가지 않게 예외만 출력
                System.err.println(dateStr + " 데이터 수집 실패: " + e.getMessage());
            }
        }

        // 결과 출력 (연속 등재 일수가 높은 순서대로)
        System.out.println("\n========================================");
        System.out.println("   최종 연속 등재 분석 결과 (개별주 포함)   ");
        System.out.println("========================================");

        continuousDaysMap.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .forEach(entry -> System.out.printf("%-10s : %d일 연속 등재 중\n", entry.getKey(), entry.getValue()));
    }

}
