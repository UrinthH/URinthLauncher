import socket, struct, sys

def packet(rid, kind, body):
    data = struct.pack('<ii', rid, kind) + body.encode() + b'\x00\x00'
    return struct.pack('<i', len(data)) + data

def receive(sock):
    head = b''
    while len(head) < 4:
        head += sock.recv(4 - len(head))
    size = struct.unpack('<i', head)[0]
    data = b''
    while len(data) < size:
        data += sock.recv(size - len(data))
    return struct.unpack('<ii', data[:8]), data[8:-2].decode(errors='replace')

sock = socket.create_connection(('127.0.0.1', 25575), timeout=15)
sock.sendall(packet(1, 3, 'probe'))
(rid, kind), _ = receive(sock)
print('login id', rid)
if rid == -1:
    sys.exit('rcon login refused')
for command in sys.argv[1:]:
    sock.sendall(packet(2, 2, command))
    print(command, '->', receive(sock)[1])
