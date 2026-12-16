package net.minecraft.util; public class Mth { public static int smallestEncompassingPowerOfTwo(int i) { return 1 << (32 - Integer.numberOfLeadingZeros(i - 1)); } }
