"""Run with the AI environment: python ai/test_clustering.py"""
import unittest,numpy as np
from clustering import cluster,unit
def f(i,key,v):
    return dict(id=i,key=key,v=unit(np.array(v,dtype=np.float32)),quality=.9,cover='')
class Groups(unittest.TestCase):
    def test_separate_identities_and_shared_photo(self):
        faces=[f(1,'a1',[1,0,0]),f(2,'a2',[1,.1,0]),f(3,'a3',[1,.15,0]),f(3,'b1',[0,1,0]),f(4,'b2',[.1,1,0])]
        groups=cluster(faces,{})
        self.assertEqual(sorted(len(x['photos']) for x in groups),[2,3])
        self.assertTrue(all(3 in x['photos'] for x in groups))
    def test_confirmed_separate_groups(self):
        faces=[f(1,'a',[1,0,0]),f(2,'b',[1,.01,0])]
        groups=cluster(faces,{'a':{'tag':'x','label':'A'},'b':{'tag':'y','label':'B'}})
        self.assertEqual({g['label'] for g in groups},{'A','B'})
    def test_same_photo_constraint(self):
        groups=cluster([f(1,'a',[1,0,0]),f(1,'b',[1,.01,0])],{})
        self.assertEqual(len(groups),2)
if __name__=='__main__':unittest.main()
