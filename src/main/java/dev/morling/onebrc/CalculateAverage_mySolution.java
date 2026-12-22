/*
 *  Copyright 2023 The original authors
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package dev.morling.onebrc;

import java.util.TreeMap;

import java.util.Map;

import java.util.List;

import java.util.Collections;

import java.util.ArrayList;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class CalculateAverage_mySolution {

    private static final String FILE = "./measurements_1B.txt";

    private static class Stats {
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        long sum = 0;
        long count = 0;

        void add(int temp) {
            if (temp < min)
                min = temp;
            if (temp > max)
                max = temp;
            sum += temp;
            count++;
        }

        void merge(Stats other) {
            if (other.min < min)
                min = other.min;
            if (other.max > max)
                max = other.max;
            sum += other.sum;
            count += other.count;
        }
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        String filePath = args.length > 0 ? args[0] : FILE;

        try (RandomAccessFile raf = new RandomAccessFile(filePath, "r");
                FileChannel channel = raf.getChannel()) {

            long fileSize = channel.size();
            int numThreads = Runtime.getRuntime().availableProcessors();
            long[] chunks = splitFile(channel, fileSize, numThreads);
            List<Map<String, Stats>> results = Collections.synchronizedList(new ArrayList<>());
            List<Thread> threads = new ArrayList<>();

            for (int i = 0; i < chunks.length - 1; i++) {
                final long start = chunks[i];
                final long end = chunks[i + 1];

                Thread thread = new Thread(() -> {
                    try {
                        results.add(processChunk(channel, start, end));
                    }
                    catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
                threads.add(thread);
                thread.start();
            }

            for (Thread thread : threads) {
                thread.join();
            }

            TreeMap<String, Stats> finalMap = new TreeMap<>();
            for (Map<String, Stats> map : results) {
                for (Map.Entry<String, Stats> entry : map.entrySet()) {
                    finalMap.merge(entry.getKey(), entry.getValue(), (existing, incoming) -> {
                        existing.merge(incoming);
                        return existing;
                    });
                }
            }

            StringBuilder sb = new StringBuilder();
            sb.append('{');
            boolean first = true;
            for (Map.Entry<String, Stats> entry : finalMap.entrySet()) {
                if (!first) {
                    sb.append(", ");
                }
                first = false;
                Stats s = entry.getValue();
                double min = s.min / 10.0;
                double max = s.max / 10.0;
                double avg = round(s.sum / 10.0, s.count);

                sb.append(entry.getKey())
                        .append('=')
                        .append(roundOneDecimal(min))
                        .append('/')
                        .append(avg)
                        .append('/')
                        .append(roundOneDecimal(max));
            }
            sb.append('}');

            System.out.println(sb);
        }
    }

    private static long[] splitFile(FileChannel channel, long fileSize, int numThreads) throws IOException {
        if (fileSize < 1024 * 1024) {
            return new long[]{ 0, fileSize };
        }
        long[] chunks = new long[numThreads + 1];
        chunks[0] = 0;
        chunks[numThreads] = fileSize;
        long chunkSize = fileSize / numThreads;

        for (int i = 1; i < numThreads; i++) {
            long pos = i * chunkSize;
            MappedByteBuffer buffer = channel.map(FileChannel.MapMode.READ_ONLY, pos, Math.min(1024, fileSize - pos));
            while (buffer.hasRemaining()) {
                if (buffer.get() == '\n') {
                    chunks[i] = pos + buffer.position();
                    break;
                }
            }
        }
        return chunks;
    }

    private static Map<String, Stats> processChunk(FileChannel channel, long start, long end) throws IOException {
        Map<String, Stats> statsMap = new HashMap<>(1024);
        long maxChunkSize = 1024L * 1024 * 1024;
        long currentPos = start;

        byte[] nameBuffer = new byte[100];

        while (currentPos < end) {
            long size = Math.min(end - currentPos, maxChunkSize);
            MappedByteBuffer buffer = channel.map(FileChannel.MapMode.READ_ONLY, currentPos, size);

            int limit = (int) size;
            if (currentPos + size < end) {
                while (limit > 0 && buffer.get(limit - 1) != '\n') {
                    limit--;
                }
            }

            int pos = 0;
            while (pos < limit) {
                int nameLen = 0;
                byte b;
                while ((b = buffer.get(pos++)) != ';') {
                    nameBuffer[nameLen++] = b;
                }

                boolean negative = false;
                if (buffer.get(pos) == '-') {
                    negative = true;
                    pos++;
                }
                int temp = 0;
                while ((b = buffer.get(pos++)) != '\n') {
                    if (b != '.' && b != '\r') {
                        temp = temp * 10 + (b - '0');
                    }
                    if (pos == limit)
                        break;
                }
                if (negative) {
                    temp = -temp;
                }

                String station = new String(nameBuffer, 0, nameLen, StandardCharsets.UTF_8);
                Stats stats = statsMap.get(station);
                if (stats == null) {
                    stats = new Stats();
                    statsMap.put(station, stats);
                }
                stats.add(temp);
            }
            currentPos += limit;
        }
        return statsMap;
    }

    private static double round(double sum, double count) {
        final var value = (Math.round(sum * 10.0) / 10.0) / count;
        return Math.round(value * 10.0) / 10.0;
    }

    private static double roundOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
