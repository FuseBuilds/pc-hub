// Draws a QR code: version 6 (41 x 41), error correction L, byte mode, up to 134 bytes. Written for Windows' own C# 5 compiler.
using System;
using System.Text;

public static class PcHubQr
{
    const int Size = 41, Blocks = 2, DataPerBlock = 68, EccPerBlock = 18;
    static readonly bool[,] dark = new bool[Size, Size];
    static readonly bool[,] fixedCell = new bool[Size, Size];

    static void Set(int x, int y, bool on)
    {
        if (x < 0 || y < 0 || x >= Size || y >= Size) return;
        dark[y, x] = on;
        fixedCell[y, x] = true;
    }

    static int Multiply(int a, int b)
    {
        int product = 0;
        for (int i = 7; i >= 0; i--)
        {
            product = (product << 1) ^ ((product >> 7) * 0x11D);
            product ^= ((b >> i) & 1) * a;
        }
        return product;
    }

    static byte[] ErrorCorrection(byte[] data)
    {
        int[] divisor = new int[EccPerBlock];
        divisor[EccPerBlock - 1] = 1;
        int root = 1;
        for (int i = 0; i < EccPerBlock; i++)
        {
            for (int j = 0; j < EccPerBlock; j++)
            {
                divisor[j] = Multiply(divisor[j], root);
                if (j + 1 < EccPerBlock) divisor[j] ^= divisor[j + 1];
            }
            root = Multiply(root, 2);
        }
        byte[] rest = new byte[EccPerBlock];
        foreach (byte b in data)
        {
            int factor = b ^ rest[0];
            Array.Copy(rest, 1, rest, 0, EccPerBlock - 1);
            rest[EccPerBlock - 1] = 0;
            for (int i = 0; i < EccPerBlock; i++) rest[i] ^= (byte)Multiply(divisor[i], factor);
        }
        return rest;
    }

    static byte[] Codewords(string text)
    {
        byte[] bytes = Encoding.UTF8.GetBytes(text);
        int capacity = Blocks * DataPerBlock;
        if (bytes.Length > capacity - 2) throw new ArgumentException("Too long for this QR code: " + bytes.Length + " bytes.");
        byte[] data = new byte[capacity];
        // A 4-bit mode (0100) and an 8-bit length come first, so every byte is shifted by half.
        data[0] = (byte)(0x40 | (bytes.Length >> 4));
        data[1] = (byte)(bytes.Length << 4);
        for (int i = 0; i < bytes.Length; i++)
        {
            data[i + 1] |= (byte)(bytes[i] >> 4);
            data[i + 2] = (byte)(bytes[i] << 4);
        }
        for (int i = bytes.Length + 2, pad = 0; i < capacity; i++, pad++) data[i] = (byte)(pad % 2 == 0 ? 0xEC : 0x11);

        byte[] result = new byte[Blocks * (DataPerBlock + EccPerBlock)];
        for (int b = 0; b < Blocks; b++)
        {
            byte[] block = new byte[DataPerBlock];
            Array.Copy(data, b * DataPerBlock, block, 0, DataPerBlock);
            byte[] ecc = ErrorCorrection(block);
            for (int i = 0; i < DataPerBlock; i++) result[i * Blocks + b] = block[i];
            for (int i = 0; i < EccPerBlock; i++) result[capacity + i * Blocks + b] = ecc[i];
        }
        return result;
    }

    static void Square(int cx, int cy, int radius, bool finder)
    {
        for (int dy = -radius; dy <= radius; dy++)
            for (int dx = -radius; dx <= radius; dx++)
            {
                int ring = Math.Max(Math.Abs(dx), Math.Abs(dy));
                Set(cx + dx, cy + dy, finder ? ring != 2 && ring != 4 : ring != 1);
            }
    }

    /// <summary>Returns the code as rows and columns, true for a dark cell. It has no border.</summary>
    public static bool[,] Make(string text)
    {
        Array.Clear(dark, 0, dark.Length);
        Array.Clear(fixedCell, 0, fixedCell.Length);
        for (int i = 0; i < Size; i++) { Set(6, i, i % 2 == 0); Set(i, 6, i % 2 == 0); }
        Square(3, 3, 4, true);
        Square(Size - 4, 3, 4, true);
        Square(3, Size - 4, 4, true);
        Square(34, 34, 2, false);

        const int format = 0x77C4; // Error correction L with mask 0
        for (int i = 0; i < 15; i++)
        {
            bool on = ((format >> i) & 1) != 0;
            if (i < 6) Set(8, i, on);
            else if (i < 8) Set(8, i + 1, on);
            else if (i == 8) Set(7, 8, on);
            else Set(14 - i, 8, on);
            if (i < 8) Set(Size - 1 - i, 8, on);
            else Set(8, Size - 15 + i, on);
        }
        Set(8, Size - 8, true);

        byte[] words = Codewords(text);
        int bit = 0;
        for (int right = Size - 1; right >= 1; right -= 2)
        {
            if (right == 6) right = 5;
            bool upward = ((right + 1) & 2) == 0;
            for (int step = 0; step < Size; step++)
                for (int j = 0; j < 2; j++)
                {
                    int x = right - j, y = upward ? Size - 1 - step : step;
                    if (fixedCell[y, x]) continue;
                    bool on = bit < words.Length * 8 && ((words[bit >> 3] >> (7 - (bit & 7))) & 1) != 0;
                    bit++;
                    dark[y, x] = on ^ ((x + y) % 2 == 0);
                }
        }
        return (bool[,])dark.Clone();
    }
}
