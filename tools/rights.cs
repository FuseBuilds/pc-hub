// Gives an account one Windows user right, or takes it away. Needs administrator.
using System;
using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Security.Principal;

public static class PcHubRights
{
    [StructLayout(LayoutKind.Sequential)]
    struct LsaString { public ushort Length, MaximumLength; public IntPtr Buffer; }

    [StructLayout(LayoutKind.Sequential)]
    struct LsaAttributes { public int Length; public IntPtr Root, Name; public uint Attributes; public IntPtr Descriptor, Quality; }

    [DllImport("advapi32.dll")] static extern uint LsaOpenPolicy(IntPtr system, ref LsaAttributes attributes, uint access, out IntPtr policy);
    [DllImport("advapi32.dll")] static extern uint LsaAddAccountRights(IntPtr policy, byte[] sid, LsaString[] rights, uint count);
    [DllImport("advapi32.dll")] static extern uint LsaRemoveAccountRights(IntPtr policy, byte[] sid, [MarshalAs(UnmanagedType.U1)] bool all, LsaString[] rights, uint count);
    [DllImport("advapi32.dll")] static extern int LsaNtStatusToWinError(uint status);
    [DllImport("advapi32.dll")] static extern uint LsaClose(IntPtr policy);

    public static void Set(string sidText, string right, bool allowed)
    {
        SecurityIdentifier id = new SecurityIdentifier(sidText);
        byte[] sid = new byte[id.BinaryLength];
        id.GetBinaryForm(sid, 0);
        LsaAttributes attributes = new LsaAttributes();
        attributes.Length = Marshal.SizeOf(typeof(LsaAttributes));
        IntPtr policy;
        Check(LsaOpenPolicy(IntPtr.Zero, ref attributes, 0x810, out policy)); // look up names, create account
        LsaString name = new LsaString();
        name.Buffer = Marshal.StringToHGlobalUni(right);
        name.Length = (ushort)(right.Length * 2);
        name.MaximumLength = (ushort)(right.Length * 2 + 2);
        try
        {
            LsaString[] rights = { name };
            uint status = allowed ? LsaAddAccountRights(policy, sid, rights, 1) : LsaRemoveAccountRights(policy, sid, false, rights, 1);
            if (allowed || status != 0xC0000034) Check(status); // taking away a right it never had is fine
        }
        finally
        {
            Marshal.FreeHGlobal(name.Buffer);
            LsaClose(policy);
        }
    }

    static void Check(uint status)
    {
        if (status != 0) throw new Win32Exception(LsaNtStatusToWinError(status));
    }
}
