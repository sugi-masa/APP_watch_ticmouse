# Query only the already registered TicWatch. Does not change pairing or drivers.
[CmdletBinding()]
param([string]$WatchName = 'TicWatch Pro 5 Enduro')
$ErrorActionPreference = 'Stop'
$root = 'HKLM:\SYSTEM\CurrentControlSet\Enum\BTHENUM'
$matchesFound = @(Get-ChildItem -LiteralPath $root | Where-Object PSChildName -Match '^Dev_[0-9A-F]{12}$' |
    Get-ChildItem | Get-ItemProperty | Where-Object FriendlyName -EQ $WatchName)
if ($matchesFound.Count -ne 1) { throw "Expected one classic Bluetooth entry for $WatchName. Found $($matchesFound.Count)." }
$address = ($matchesFound[0].PSParentPath -split 'Dev_')[-1]
if ($address -notmatch '^[0-9A-F]{12}$') { throw 'Invalid device address.' }
if (-not ('TicSdpProbe' -as [type])) {
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
using System.Text;

public static class TicSdpProbe {
    [StructLayout(LayoutKind.Sequential, Pack=1)]
    struct Address { public ushort family; public ulong value; public Guid service; public uint port; }
    [StructLayout(LayoutKind.Sequential)]
    struct Query {
        public int size;
        public IntPtr name, service, version, comment;
        public int ns;
        public IntPtr provider, context;
        public int protocols;
        public IntPtr protocolList, query;
        public int addressCount;
        public IntPtr addresses;
        public int flags;
        public IntPtr blob;
    }
    const int NS_BTH=16, AF_BTH=32, LUP_FLUSHCACHE=0x1000, LUP_RETURN_BLOB=0x200;
    [DllImport("ws2_32.dll")] static extern int WSAStartup(ushort version, IntPtr data);
    [DllImport("ws2_32.dll")] static extern int WSACleanup();
    [DllImport("ws2_32.dll", CharSet=CharSet.Unicode, SetLastError=true)]
    static extern int WSAAddressToStringW(ref Address addr, int size, IntPtr provider, StringBuilder result, ref int len);
    [DllImport("ws2_32.dll", SetLastError=true)]
    static extern int WSALookupServiceBeginW(ref Query query, int flags, out IntPtr handle);
    [DllImport("ws2_32.dll", SetLastError=true)]
    static extern int WSALookupServiceNextW(IntPtr handle, int flags, ref int size, IntPtr result);
    [DllImport("ws2_32.dll")] static extern int WSALookupServiceEnd(IntPtr handle);

    static string Failure(int error) {
        if (error==10102 || error==10110 || error==10108) return "NO_RECORD";
        return "ERROR " + error;
    }
    public static string Probe(ulong mac, Guid service) {
        IntPtr buffer=Marshal.AllocHGlobal(65536);
        Query q = new Query();
        IntPtr handle = IntPtr.Zero;
        bool started=false, opened=false;
        try {
            int err=WSAStartup(0x0202,buffer);
            if (err!=0) return "STARTUP_ERROR " + err;
            started=true;
            Address addr=new Address {family=AF_BTH,value=mac};
            int len=128;
            StringBuilder text=new StringBuilder(len);
            if (WSAAddressToStringW(ref addr,Marshal.SizeOf(addr),IntPtr.Zero,text,ref len)!=0)
                return "ADDRESS_ERROR " + Marshal.GetLastWin32Error();
            q.size=Marshal.SizeOf(q);
            q.ns=NS_BTH;
            q.context=Marshal.StringToHGlobalUni(text.ToString());
            q.service=Marshal.AllocHGlobal(16);
            Marshal.StructureToPtr(service,q.service,false);
            if (WSALookupServiceBeginW(ref q,LUP_FLUSHCACHE | LUP_RETURN_BLOB,out handle)!=0)
                return Failure(Marshal.GetLastWin32Error());
            opened=true;
            int size=65536;
            Marshal.StructureToPtr(new Query {size=q.size},buffer,false);
            if (WSALookupServiceNextW(handle,LUP_RETURN_BLOB,ref size,buffer)!=0)
                return Failure(Marshal.GetLastWin32Error());
            Query result=(Query)Marshal.PtrToStructure(buffer,typeof(Query));
            return result.blob!=IntPtr.Zero && Marshal.ReadInt32(result.blob)>0 ? "FOUND" : "EMPTY_REPLY";
        } finally {
            if(opened) WSALookupServiceEnd(handle);
            if(started) WSACleanup();
            Marshal.FreeHGlobal(q.service);
            Marshal.FreeHGlobal(q.context);
            Marshal.FreeHGlobal(buffer);
        }
    }
}
'@
}
$mac = [Convert]::ToUInt64($address,16)
Write-Output "Watch: $WatchName"
Write-Output 'Reading live Bluetooth Classic service records ...'
$hid = [TicSdpProbe]::Probe($mac, [guid]'00001124-0000-1000-8000-00805F9B34FB')
Write-Output "Live HID (0x1124): $hid"
if ($hid -ne 'FOUND') {
    $control = [TicSdpProbe]::Probe($mac, [guid]'00000100-0000-1000-8000-00805F9B34FB')
    Write-Output "Live L2CAP control query: $control"
    if ($control -ne 'FOUND') { Write-Output 'Inconclusive: could not confirm the watch is responding.' }
}
$nodes = @(Get-ChildItem -LiteralPath $root | Where-Object PSChildName -Like '{00001124-*' |
    Get-ChildItem | Where-Object PSChildName -Like "*$address*")
Write-Output "Windows HID registry entries for this watch: $($nodes.Count)"
if (Get-Command Get-PnpDevice -ErrorAction SilentlyContinue) {
    foreach ($node in $nodes) {
        $id = 'BTHENUM\' + ($node.Name.Split('\')[-2..-1] -join '\')
        $driver = Get-PnpDevice -InstanceId $id -ErrorAction SilentlyContinue
        if (!$driver) { continue }
        Write-Output "HID driver: $($driver.Service) status=$($driver.Status) present=$($driver.Present)"
        $children = (Get-PnpDeviceProperty -InstanceId $id -KeyName DEVPKEY_Device_Children -ErrorAction SilentlyContinue).Data
        if ($children) {
            Get-PnpDevice -InstanceId $children | Select-Object FriendlyName, Class, Status, Service
        } else {
            Write-Output 'No child input devices reported. Verify the HID connection on the watch.'
        }
    }
}
