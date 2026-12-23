package com.wormzjl.icheme.science.fluid.solver;

import static org.junit.jupiter.api.Assertions.*;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;
import com.wormzjl.icheme.science.fluid.linalg.*;
import java.util.*;

class SparseNewtonTest {
    @Test void aReusedDerivativeIsOnlyAGuessAndStillConvergesAfterInputChanges() {
        double[] target={2};var equations=new SparseNewton.Equations(){
            public int size(){return 1;}
            public int[][] columnRows(){return new int[][]{{0}};}
            public double[] residual(double[] x){return new double[]{Math.exp(x[0])-target[0]};}
        };
        var workspace=new SparseNewton.Workspace();var first=SparseNewton.solve(equations,new double[]{0},SparseNewton.Settings.defaults(),()->{},workspace);
        target[0]=2.01;var warm=SparseNewton.solve(equations,first.variables(),SparseNewton.Settings.defaults(),()->{},workspace);
        assertEquals(Math.log(2.01),warm.variables()[0],1e-8);
        target[0]=1000;var changed=SparseNewton.solve(equations,warm.variables(),SparseNewton.Settings.defaults(),()->{},workspace);
        assertEquals(Math.log(1000),changed.variables()[0],1e-8);
    }
    @Test void coupledNonlinearSystemConvergesWithoutMutatingTheInitialGuess() {
        var equations=new SparseNewton.Equations(){
            public int size(){return 2;}
            public int[][] columnRows(){return new int[][]{{0,1},{0,1}};}
            public double[] residual(double[] x){return new double[]{x[0]*x[0]+x[1]-5,x[0]+x[1]*x[1]-5};}
        };
        double[] initial={1,1};var result=SparseNewton.solve(equations,initial,SparseNewton.Settings.defaults(),()->{});
        double root=(-1+Math.sqrt(21))/2;assertArrayEquals(new double[]{root,root},result.variables(),1e-8);
        assertArrayEquals(new double[]{1,1},initial);assertTrue(result.residualNorm()<1e-8);
    }
    /** Equations that say they are dense are solved on the shared pattern of their size, never asked for their rows, with the
     * result of the same equations declared row by row; two sizes do not meet. */
    @Test void denseEquationsSolveOnTheSharedPatternOfTheirSize() {
        for(int size:new int[]{2,3,2}) {
            double[] start=new double[size];Arrays.fill(start,1);
            var declared=new SparseNewton.Equations(){
                public int size(){return size;}
                public double[] residual(double[] x){double sum=0;for(double value:x)sum+=value;double[] f=new double[size];for(int i=0;i<size;i++)f[i]=x[i]*x[i]+sum-5-i;return f;}
            };
            var dense=new SparseNewton.Equations(){
                public int size(){return size;}
                public boolean dense(){return true;}
                public int[][] columnRows(){throw new AssertionError("A dense pattern is a function of the size");}
                public double[] residual(double[] x){return declared.residual(x);}
            };
            var expected=SparseNewton.solve(declared,start,SparseNewton.Settings.defaults(),()->{});
            for(int repeat=0;repeat<2;repeat++) {
                var result=SparseNewton.solve(dense,start,SparseNewton.Settings.defaults(),()->{});
                assertArrayEquals(expected.variables(),result.variables());assertEquals(size,result.colors());
                assertEquals(expected.colors(),result.colors());assertEquals(expected.iterations(),result.iterations());assertEquals(expected.jacobianNonzeros(),result.jacobianNonzeros());
            }
        }
    }
    @Test void structuralColoringBatchesIndependentEquationsAndCancellationPropagates() {
        var equations=new SparseNewton.Equations(){
            public int size(){return 100;}
            public int[][] columnRows(){int[][] rows=new int[100][1];for(int i=0;i<100;i++)rows[i][0]=i;return rows;}
            public double[] residual(double[] x){double[] r=new double[100];for(int i=0;i<100;i++)r[i]=Math.exp(x[i])-2;return r;}
        };
        var result=SparseNewton.solve(equations,new double[100],SparseNewton.Settings.defaults(),()->{});
        assertEquals(1,result.colors());assertEquals(100,result.jacobianNonzeros());assertTrue(result.residualEvaluations()<30);
        assertEquals(Math.log(2),result.variables()[73],1e-8);
        assertThrows(CancellationException.class,()->SparseNewton.solve(equations,new double[100],SparseNewton.Settings.defaults(),()->{throw new CancellationException();}));
    }
    @Test void infeasibleEquationsCannotBeReportedAsConverged() {
        var equations=new SparseNewton.Equations(){
            public int size(){return 1;}
            public int[][] columnRows(){return new int[][]{{0}};}
            public double[] residual(double[] x){return new double[]{x[0]*x[0]+1};}
        };
        assertThrows(SparseNewton.Nonconvergence.class,()->SparseNewton.solve(equations,new double[]{1},SparseNewton.Settings.defaults(),()->{}));
    }
    /** Batch 2026-11-23-drum-island-hold (D1): at a column port's restart a trace phase underflowed to 1e-308 mol and the
     * block Jacobian took infinite entries; the solve must fail that iterate as a singular one fails, with its point, so the
     * step solver's recovery can fold the phase. */
    @Test void aNonFiniteJacobianFailsTheIterateWithItsPoint() {
        var poisoned=new SparseNewton.Equations(){
            public int size(){return 1;}
            public int[][] columnRows(){return new int[][]{{0}};}
            public double[] residual(double[] x){return new double[]{2*x[0]-4};}
            @Override public int differentiateEntries(double[] variables,double[] residual,double differenceStep,int[] entryOffsets,int[] entryRows,double[] entries,Runnable checkpoint) {
                entries[0]=Double.POSITIVE_INFINITY;return 0;
            }
        };
        var workspace=new SparseNewton.Workspace();double[] start={.5};
        var failure=assertThrows(SparseNewton.Nonconvergence.class,()->SparseNewton.solve(poisoned,start,SparseNewton.Settings.defaults(),()->{},workspace));
        assertEquals("Non-finite Newton Jacobian",failure.getMessage());
        assertArrayEquals(start,failure.lastVariables(),0.0,"the failed iterate's point");
        assertNull(failure.phaseHold(),"a numerical failure, no phase hold");
        var healthy=new SparseNewton.Equations(){
            public int size(){return 1;}
            public int[][] columnRows(){return new int[][]{{0}};}
            public double[] residual(double[] x){return new double[]{2*x[0]-4};}
        };
        assertEquals(2,SparseNewton.solve(healthy,start,SparseNewton.Settings.defaults(),()->{},workspace).variables()[0],1e-8,"the invalidated workspace solves again");
    }

    // ---------------- from StructuralReuseTest ----------------
    @Test void forkReusesStructureButMustBuildFreshNumericFactorsForChangedCoefficients() {
        var workspace=new SparseNewton.Workspace();var settings=new SparseNewton.Settings(1,1e-12,1,8);
        var first=new SparseNewton.Equations(){public int size(){return 1;}public int[][] columnRows(){return new int[][]{{0}};}public double[] residual(double[] x){return new double[]{2*x[0]-4};}};
        assertEquals(2,SparseNewton.solve(first,new double[]{0},settings,()->{},workspace).variables()[0]);
        var second=new SparseNewton.Equations(){public int size(){return 1;}public int[][] columnRows(){throw new AssertionError("Sparsity should already be compiled");}public double[] residual(double[] x){return new double[]{4*x[0]-16};}};
        assertEquals(4,SparseNewton.solve(second,new double[]{0},settings,()->{},workspace.forkStructure()).variables()[0]);
        assertEquals(2,SparseNewton.solve(first,new double[]{0},settings,()->{},workspace).variables()[0]);
    }
    @Test void reusedPermutationRemainsValidWhenNumericZerosBecomeNonzero() {
        int n=130;int[] diagonalOffsets=new int[n+1],diagonalRows=new int[n];double[] diagonal=new double[n];
        for(int i=0;i<n;i++){diagonalOffsets[i]=i;diagonalRows[i]=i;diagonal[i]=2;}diagonalOffsets[n]=n;
        var ordering=SparseLuSolver.prepareOrdering(new SparseMatrix(n,diagonalOffsets,diagonalRows,diagonal));
        int[] offsets=new int[n+1];var rows=new ArrayList<Integer>();var values=new ArrayList<Double>();double[] rhs=new double[n];
        for(int col=0;col<n;col++){offsets[col]=rows.size();for(int row=Math.max(0,col-1);row<=Math.min(n-1,col+1);row++){rows.add(row);values.add(row==col?5.0:-1.0);rhs[row]+=row==col?5:-1;}}offsets[n]=rows.size();
        var changed=new SparseMatrix(n,offsets,rows.stream().mapToInt(Integer::intValue).toArray(),values.stream().mapToDouble(Double::doubleValue).toArray());
        for(double value:SparseLuSolver.factor(changed,ordering).solve(rhs))assertEquals(1,value,1e-12);
        assertThrows(IllegalArgumentException.class,()->SparseLuSolver.factor(new SparseMatrix(1,new int[]{0,1},new int[]{0},new double[]{1}),ordering));
    }
    @Test void staleTimestepPreconditionerCannotDetermineConvergenceAgainstOldEquations() {
        var workspace=new SparseNewton.Workspace();var settings=new SparseNewton.Settings(8,1e-12,1,8);
        var first=new SparseNewton.Equations(){public int size(){return 1;}public int[][] columnRows(){return new int[][]{{0}};}public double[] residual(double[] x){return new double[]{2*x[0]-4};}};
        SparseNewton.solve(first,new double[]{0},settings,()->{},workspace);
        var changed=new SparseNewton.Equations(){public int size(){return 1;}public int[][] columnRows(){return new int[][]{{0}};}public double[] residual(double[] x){return new double[]{-4*x[0]-16};}};
        var result=SparseNewton.solve(changed,new double[]{0},settings,()->{},workspace.forkPreconditioner());
        assertEquals(-4,result.variables()[0]);assertEquals(0,changed.residual(result.variables())[0]);assertEquals(2,SparseNewton.solve(first,new double[]{0},settings,()->{},workspace).variables()[0]);
    }
}
