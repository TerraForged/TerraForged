/*
 * MIT License
 *
 * Copyright (c) 2021 TerraForged
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.terraforged.engine.util.fastpoisson;

import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.noise.Source;
import com.terraforged.noise.util.NoiseUtil;

import javax.swing.*;
import java.awt.image.BufferedImage;
import java.util.Random;

public class Viewer {

    public static void main(String[] args) {
        Random random = new Random(12345);
        FastPoisson poisson = new FastPoisson();
        BufferedImage image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
        JLabel label = new JLabel(new ImageIcon(image));
        render(0, 0, image, poisson, random, label);
        JFrame frame = new JFrame();
        frame.add(label);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setVisible(true);
    }

    private static void render(float ox, float oz, BufferedImage image, FastPoisson poisson, Random random, JLabel label) {
        render(ox, oz, image, poisson, random);
//        label.repaint();
        label.setIcon(new ImageIcon(image.getScaledInstance(512, 512, BufferedImage.SCALE_FAST)));

        SwingUtilities.invokeLater(() -> {
            try {
                Thread.sleep(20L);
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
            render(ox, oz + 0.5F, image, poisson, random, label);
        });
    }

    private static void render(float px, float pz, BufferedImage image, FastPoisson poisson, Random random) {
        int ix = (int) px;
        int iz = (int) pz;
        int chunkX = ix >> 4;
        int chunkZ = iz >> 4;
        boolean lines = true;

        PosUtil.iterate(0, 0, image.getWidth(), image.getHeight(), image, (dx, dz, img) -> {
            int x = NoiseUtil.round(ix + dx);
            int z = NoiseUtil.round(iz + dz);
            int xx = x & 15;
            int zz = z & 15;
            int color = xx == 0 || zz == 0 ? 0x000000 : 0x222222;
            image.setRGB(dx, dz, color);
        });

        FastPoissonContext config = new FastPoissonContext(4, 0.75F, 0.2F, Source.ONE);

        long start = System.currentTimeMillis();
        int lengthX = image.getWidth() >> 4;
        int lengthZ = image.getHeight() >> 4;
        PosUtil.iterate(chunkX, chunkZ, lengthX + 1, lengthZ + 1, null, (cx, cz, ctx) -> {
            int color = NoiseUtil.hash(cx, cz);
            random.setSeed(PosUtil.pack(cx, cz));
            poisson.visit(1, cx, cz, random, config, image, (x, z, img) -> {
                int relX = x - ix;
                int relZ = z - iz;
                if (PosUtil.contains(relX, relZ, 0, 0, image.getWidth(), image.getHeight())) {
                    image.setRGB(relX, relZ, color);
                }
            });
        });
        long time = System.currentTimeMillis() - start;
//        System.out.println(time + "ms");
    }
}
